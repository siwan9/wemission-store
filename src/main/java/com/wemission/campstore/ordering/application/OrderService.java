package com.wemission.campstore.ordering.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wemission.campstore.ordering.domain.OrderLine;
import com.wemission.campstore.ordering.domain.PaymentMethod;
import com.wemission.campstore.ordering.domain.Sale;
import com.wemission.campstore.ordering.infrastructure.StoreRepository;
import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.catalog.application.InventoryService;
import com.wemission.campstore.catalog.domain.Menu;

@Service
public class OrderService {
	public record OrderItem(long menuId, int quantity, List<Long> optionIds) {
	}
	private record VariantKey(long menuId, List<Long> optionIds) {
	}

	private final StoreRepository repository;
	private final CampService camps;
	private final MenuService menuService;
	private final InventoryService inventory;

	public OrderService(StoreRepository repository, CampService camps, MenuService menuService,
		InventoryService inventory) {
		this.repository = repository;
		this.camps = camps;
		this.menuService = menuService;
		this.inventory = inventory;
	}

	@Transactional
	public int place(UUID token, long sessionId, Map<Long, Integer> quantities) {
		return place(token, sessionId, quantities, Map.of());
	}

	@Transactional
	public int place(UUID token, long sessionId, Map<Long, Integer> quantities,
		Map<Long, List<Long>> selectedOptions) {
		return placeItems(token, sessionId, quantities.entrySet().stream()
			.map(entry -> new OrderItem(entry.getKey(), entry.getValue(),
				selectedOptions.getOrDefault(entry.getKey(), List.of())))
			.toList());
	}

	@Transactional
	public int placeItems(UUID token, long sessionId, List<OrderItem> items) {
		return placeItems(token, sessionId, items, PaymentMethod.ACCOUNT_TRANSFER);
	}

	@Transactional
	public int placeItems(UUID token, long sessionId, List<OrderItem> items, PaymentMethod paymentMethod) {
		return placeItems(token, sessionId, items, paymentMethod, false);
	}

	@Transactional
	public int placeItems(UUID token, long sessionId, List<OrderItem> items,
		PaymentMethod paymentMethod, boolean immediatePickup) {
		return placeItems(token, sessionId, items, paymentMethod, immediatePickup, "");
	}

	@Transactional
	public int placeItems(UUID token, long sessionId, List<OrderItem> items,
		PaymentMethod paymentMethod, boolean immediatePickup, String memo) {
		return placeItems(token, sessionId, items, paymentMethod, immediatePickup, memo, false);
	}

	@Transactional
	public int placeItems(UUID token, long sessionId, List<OrderItem> items,
		PaymentMethod paymentMethod, boolean immediatePickup, String memo,
		boolean allowInsufficientStock) {
		if (paymentMethod != PaymentMethod.ACCOUNT_TRANSFER && paymentMethod != PaymentMethod.CASH)
			throw new IllegalArgumentException("결제 방법을 선택해주세요.");
		var session = camps.lockSession(sessionId);
		var existing = repository.findSale(token);
		if (existing.isPresent())
			return existing.get().getOrderNumber();
		if (session.closed())
			throw new IllegalArgumentException("종료된 영업에는 주문을 추가할 수 없습니다.");
		if (!session.started())
			throw new IllegalArgumentException("영업을 먼저 시작해주세요.");
		var businessDay = repository.lockDay(session.date());
		var menus = repository.menusForSession(sessionId);
		var lines = new ArrayList<OrderLine>();
		if (items.size() > 100)
			throw new IllegalArgumentException("주문 항목이 너무 많습니다.");
		var merged = new LinkedHashMap<VariantKey, Integer>();
		for (var item : items) {
			if (item.quantity() == 0)
				continue;
			if (item.quantity() < 0 || item.quantity() > 99)
				throw new IllegalArgumentException("수량은 1~99개여야 합니다.");
			if (item.optionIds().size() > 100)
				throw new IllegalArgumentException("옵션 수량이 너무 많습니다.");
			var key = new VariantKey(item.menuId(), item.optionIds().stream().sorted().toList());
			int quantity = Math.addExact(merged.getOrDefault(key, 0), item.quantity());
			if (quantity > 99)
				throw new IllegalArgumentException("같은 옵션의 메뉴는 최대 99개까지 주문할 수 있습니다.");
			merged.put(key, quantity);
		}
		for (var entry : merged.entrySet()) {
			var item = new OrderItem(entry.getKey().menuId(), entry.getValue(), entry.getKey().optionIds());
			var menu = menus.stream()
				.filter(m -> m.id() == item.menuId())
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("판매 중인 메뉴가 아닙니다."));
			lines.add(prepareLine(menu, item.quantity(), item.optionIds()));
		}
		if (lines.isEmpty())
			throw new IllegalArgumentException("메뉴를 하나 이상 선택해주세요.");
		int orderNumber = repository.nextOrderNumber(sessionId);
		repository.save(new Sale(token, businessDay, sessionId, orderNumber,
			paymentMethod, lines, immediatePickup, camps.receiptAccountInfo(), memo));
		repository.flush();
		var quantities = new LinkedHashMap<Long, Integer>();
		for (var entry : merged.entrySet())
			quantities.merge(entry.getKey().menuId(), entry.getValue(), Integer::sum);
		if (allowInsufficientStock)
			inventory.syncReservation(token, quantities, true);
		else
			inventory.syncReservation(token, quantities);
		return orderNumber;
	}

	public OrderLine prepareLine(Menu menu, int quantity, List<Long> optionIds) {
		if (optionIds.size() > 100)
			throw new IllegalArgumentException("옵션 수량이 너무 많습니다.");
		var availableOptions = menuService.options(menu.id());
		var optionQuantities = new LinkedHashMap<Long, Integer>();
		for (Long optionId : optionIds)
			optionQuantities.merge(optionId, 1, Integer::sum);
		int unitPrice = menu.price();
		var optionNames = new ArrayList<String>();
		for (var selection : optionQuantities.entrySet()) {
			if (selection.getValue() > 10)
				throw new IllegalArgumentException("한 옵션은 최대 10번까지 추가할 수 있습니다.");
			var option = availableOptions.stream().filter(candidate -> candidate.id() == selection.getKey())
				.findFirst().orElseThrow(() -> new IllegalArgumentException("선택할 수 없는 메뉴 옵션입니다."));
			unitPrice = Math.addExact(unitPrice,
				Math.multiplyExact(option.additionalPrice(), selection.getValue()));
			optionNames.add(option.name() + (selection.getValue() > 1 ? " ×" + selection.getValue() : ""));
		}
		String displayName = optionNames.isEmpty() ? menu.name()
			: menu.name() + " (" + String.join(", ", optionNames) + ")";
		if (displayName.length() > 1000)
			throw new IllegalArgumentException("옵션 이름이 너무 깁니다.");
		return new OrderLine(new Menu(menu.id(), displayName, unitPrice), quantity, optionIds);
	}
}
