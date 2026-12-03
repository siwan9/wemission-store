package com.wemission.campstore.ordering.application;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.catalog.application.InventoryService;
import com.wemission.campstore.catalog.domain.Menu;
import com.wemission.campstore.ordering.domain.PaymentMethod;
import com.wemission.campstore.ordering.domain.Sale;
import com.wemission.campstore.ordering.domain.SaleStatus;

@Service
public class KitchenService {
	private static final DateTimeFormatter REVISION_TIME = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
	private static final DateTimeFormatter ORDER_TIME = DateTimeFormatter.ofPattern("HH:mm");
	private final JdbcTemplate jdbc;
	private final CampService camps;
	private final MenuService menus;
	private final OrderService orderService;
	private final InventoryService inventory;

	public KitchenService(JdbcTemplate jdbc, CampService camps, MenuService menus,
		OrderService orderService, InventoryService inventory) {
		this.jdbc = jdbc;
		this.camps = camps;
		this.menus = menus;
		this.orderService = orderService;
		this.inventory = inventory;
	}

	public record Item(long lineId, long menuId, String name, int price, int quantity, String optionIds) {
		public long subtotal() {
			return Math.multiplyExact((long)price, quantity);
		}
	}

	public record CartItem(Long lineId, long menuId, int quantity, List<Long> optionIds) {
	}

	public record RevisionItem(long menuId, String name, int price, int quantity, String optionIds) {
		public long subtotal() {
			return Math.multiplyExact((long)price, quantity);
		}
	}

	public record RevisionChange(boolean added, String name, int quantity, long amount, String amountText) {
	}

	public record Revision(int number, String revisedAt, long beforeTotal, long afterTotal,
		long difference, String differenceText, List<RevisionItem> beforeItems,
		List<RevisionItem> afterItems, List<RevisionChange> changes) {
	}

	private record RevisionKey(long menuId, String name, int price, String optionIds) {
	}

	private record StagedItem(String stage, RevisionItem item) {
	}

	public record OrderCard(UUID id, int orderNumber, String createdAt, long total,
		PaymentMethod paymentMethod, SaleStatus status, String memo,
		List<Item> items, Map<Long, Integer> quantities, List<Revision> revisions) {
	}

	public List<OrderCard> orders(long sessionId, SaleStatus status) {
		return jdbc.query("select id, order_number, created_at, total, payment_method, status, memo from sale "
				+ "where session_id = ? and status = ? order by order_number desc",
			(rs, row) -> {
				UUID id = UUID.fromString(rs.getString("id"));
				List<Item> items = jdbc.query(
					"select id, menu_id, name, price, quantity, option_ids from sale_line where sale_id = ? order by id",
					(line, index) -> new Item(line.getLong("id"), line.getLong("menu_id"), line.getString("name"),
						line.getInt("price"), line.getInt("quantity"), line.getString("option_ids")), id.toString());
				Map<Long, Integer> quantities = new HashMap<>();
				items.forEach(item -> quantities.merge(item.menuId(), item.quantity(), Integer::sum));
				String createdAt = rs.getTimestamp("created_at").toInstant()
					.atZone(ZoneId.of("Asia/Seoul")).format(ORDER_TIME);
				return new OrderCard(id, rs.getInt("order_number"), createdAt, rs.getLong("total"),
					PaymentMethod.valueOf(rs.getString("payment_method")),
					SaleStatus.valueOf(rs.getString("status")), rs.getString("memo"),
					items, quantities, revisions(id));
			}, sessionId, status.name());
	}

	public List<Integer> orderNumbers(long sessionId, SaleStatus status) {
		return jdbc.queryForList("select order_number from sale where session_id = ? and status = ? "
			+ "order by order_number", Integer.class, sessionId, status.name());
	}

	@Transactional
	public void changeStatus(UUID id, SaleStatus next) {
		if (next == SaleStatus.COOKING) {
			lockedOrder(id, SaleStatus.COMPLETED, SaleStatus.CANCELLED);
			inventory.syncReservation(id, menuQuantities(lines(id)), true);
		}
		else if (next == SaleStatus.COMPLETED)
			lockedOrder(id, SaleStatus.COOKING, SaleStatus.PICKED_UP);
		else if (next == SaleStatus.PICKED_UP)
			lockedOrder(id, SaleStatus.COMPLETED);
		else if (next == SaleStatus.CANCELLED) {
			lockedCookingOrder(id);
			inventory.releaseReservation(id);
		}
		jdbc.update("update sale set status = ? where id = ?", next.name(), id.toString());
	}

	@Transactional
	public void cancelFromSession(UUID id, long sessionId) {
		if (lockedCookingOrder(id) != sessionId)
			throw new IllegalArgumentException("해당 영업의 주문이 아닙니다.");
		inventory.releaseReservation(id);
		jdbc.update("update sale set status = ? where id = ?",
			SaleStatus.CANCELLED.name(), id.toString());
	}

	@Transactional
	public long revise(UUID id, Map<Long, Integer> quantities) {
		List<Item> previous = lines(id);
		Map<Long, Integer> lineQuantities = new HashMap<>();
		Long addMenuId = null;
		int addQuantity = 0;
		for (var entry : quantities.entrySet()) {
			var matches = previous.stream().filter(item -> item.menuId() == entry.getKey()).toList();
			if (matches.size() > 1)
				throw new IllegalArgumentException("옵션별 메뉴는 주문 화면에서 각각 수정해주세요.");
			if (matches.size() == 1)
				lineQuantities.put(matches.get(0).lineId(), entry.getValue());
			else if (entry.getValue() > 0) {
				if (addMenuId != null)
					throw new IllegalArgumentException("한 번에 추가할 메뉴는 하나만 선택해주세요.");
				addMenuId = entry.getKey();
				addQuantity = entry.getValue();
			}
		}
		return reviseLines(id, lineQuantities, addMenuId, addQuantity);
	}

	@Transactional
	public long reviseLines(UUID id, Map<Long, Integer> quantities, Long addMenuId, int addQuantity) {
		long sessionId = lockedCookingOrder(id);
		long previousTotal = jdbc.queryForObject("select total from sale where id = ?", Long.class, id.toString());
		List<Item> before = lines(id);
		Map<Long, Item> previous = new HashMap<>();
		before.forEach(item -> previous.put(item.lineId(), item));
		var available = menus.forSession(sessionId).stream()
			.collect(java.util.stream.Collectors.toMap(MenuService.MenuItem::id, item -> item));
		List<Item> revised = new ArrayList<>();
		long total = 0;
		for (var entry : quantities.entrySet()) {
			int quantity = entry.getValue();
			if (quantity < 0 || quantity > 99)
				throw new IllegalArgumentException("수량은 0~99개여야 합니다.");
			if (quantity == 0)
				continue;
			Item old = previous.get(entry.getKey());
			if (old == null)
				throw new IllegalArgumentException("주문 항목을 찾을 수 없습니다.");
			Item item = new Item(old.lineId(), old.menuId(), old.name(), old.price(), quantity, old.optionIds());
			revised.add(item);
			total = Math.addExact(total, Math.multiplyExact((long)item.price(), quantity));
		}
		if (addMenuId != null) {
			if (addQuantity < 1 || addQuantity > 99)
				throw new IllegalArgumentException("수량은 1~99개여야 합니다.");
			var added = available.get(addMenuId);
			if (added == null)
				throw new IllegalArgumentException("판매 중인 메뉴가 아닙니다.");
			revised.add(new Item(0, added.id(), added.name(), added.price(), addQuantity, ""));
			total = Math.addExact(total, Math.multiplyExact((long)added.price(), addQuantity));
		}
		if (revised.isEmpty())
			throw new IllegalArgumentException("메뉴를 하나 이상 남겨주세요. 주문 전체를 없애려면 영구 삭제를 사용하세요.");
		return saveRevision(id, previousTotal, total, before, revised, false);
	}

	@Transactional
	public long reviseCart(UUID id, long sessionId, List<CartItem> cartItems) {
		String memo = jdbc.queryForObject("select memo from sale where id = ?", String.class, id.toString());
		return reviseCart(id, sessionId, cartItems, memo);
	}

	@Transactional
	public long reviseCart(UUID id, long sessionId, List<CartItem> cartItems, String memo) {
		return reviseCart(id, sessionId, cartItems, memo, false);
	}

	@Transactional
	public long reviseCart(UUID id, long sessionId, List<CartItem> cartItems, String memo,
		boolean allowInsufficientStock) {
		String normalizedMemo = Sale.normalizeMemo(memo);
		if (lockedCookingOrder(id) != sessionId)
			throw new IllegalArgumentException("해당 영업의 주문이 아닙니다.");
		if (cartItems.isEmpty() || cartItems.size() > 100)
			throw new IllegalArgumentException("주문에 메뉴를 1~100개 남겨주세요.");
		long previousTotal = jdbc.queryForObject("select total from sale where id = ?", Long.class, id.toString());
		List<Item> before = lines(id);
		Map<Long, Item> previous = new HashMap<>();
		before.forEach(item -> previous.put(item.lineId(), item));
		var available = menus.forSession(sessionId).stream()
			.collect(java.util.stream.Collectors.toMap(MenuService.MenuItem::id, item -> item));
		var usedLineIds = new HashSet<Long>();
		var revised = new ArrayList<Item>();
		long total = 0;
		for (var cartItem : cartItems) {
			int quantity = cartItem.quantity();
			if (quantity < 1 || quantity > 99)
				throw new IllegalArgumentException("수량은 1~99개여야 합니다.");
			Item revisedItem;
			if (cartItem.lineId() != null) {
				Item old = previous.get(cartItem.lineId());
				if (old == null || old.menuId() != cartItem.menuId() || !usedLineIds.add(old.lineId()))
					throw new IllegalArgumentException("주문 항목을 확인해주세요.");
				String submittedOptions = cartItem.optionIds().stream().sorted()
					.map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
				if (!old.optionIds().equals(submittedOptions))
					throw new IllegalArgumentException("주문 옵션이 변경되었습니다. 다시 확인해주세요.");
				revisedItem = new Item(old.lineId(), old.menuId(), old.name(), old.price(),
					quantity, old.optionIds());
			} else {
				var menu = available.get(cartItem.menuId());
				if (menu == null)
					throw new IllegalArgumentException("판매 중인 메뉴가 아닙니다.");
				var line = orderService.prepareLine(
					new Menu(menu.id(), menu.name(), menu.price()), quantity, cartItem.optionIds());
				String optionIds = line.optionIds().stream().sorted()
					.map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
				revisedItem = new Item(0, menu.id(), line.menu().name(), line.menu().price(),
					quantity, optionIds);
			}
			revised.add(revisedItem);
			total = Math.addExact(total, Math.multiplyExact((long)revisedItem.price(), quantity));
		}
		long difference = saveRevision(id, previousTotal, total, before, revised, allowInsufficientStock);
		jdbc.update("update sale set memo = ? where id = ?", normalizedMemo, id.toString());
		return difference;
	}

	private long saveRevision(UUID id, long beforeTotal, long afterTotal,
		List<Item> before, List<Item> after, boolean allowInsufficientStock) {
		if (itemQuantities(before).equals(itemQuantities(after)))
			return 0;
		if (allowInsufficientStock)
			inventory.syncReservation(id, menuQuantities(after), true);
		else
			inventory.syncReservation(id, menuQuantities(after));
		long difference = Math.subtractExact(afterTotal, beforeTotal);
		int number = jdbc.queryForObject("select coalesce(max(revision_number), 0) + 1 "
			+ "from sale_revision where sale_id = ?", Integer.class, id.toString());
		long revisionId = jdbc.queryForObject("insert into sale_revision "
			+ "(sale_id, revision_number, before_total, after_total) values (?, ?, ?, ?) returning id",
			Long.class, id.toString(), number, beforeTotal, afterTotal);
		saveSnapshotLines(revisionId, "BEFORE", before);
		saveSnapshotLines(revisionId, "AFTER", after);
		jdbc.update("delete from sale_line where sale_id = ?", id.toString());
		for (Item item : after)
			jdbc.update("insert into sale_line (sale_id, menu_id, name, price, quantity, option_ids) "
				+ "values (?, ?, ?, ?, ?, ?)",
				id.toString(), item.menuId(), item.name(), item.price(), item.quantity(), item.optionIds());
		jdbc.update("update sale set total = ? where id = ?", afterTotal, id.toString());
		return difference;
	}

	private Map<RevisionKey, Integer> itemQuantities(List<Item> items) {
		var counts = new HashMap<RevisionKey, Integer>();
		for (Item item : items)
			counts.merge(new RevisionKey(item.menuId(), item.name(), item.price(),
				item.optionIds()), item.quantity(), Integer::sum);
		return counts;
	}

	private Map<Long, Integer> menuQuantities(List<Item> items) {
		var quantities = new HashMap<Long, Integer>();
		for (Item item : items)
			quantities.merge(item.menuId(), item.quantity(), Math::addExact);
		return quantities;
	}

	private void saveSnapshotLines(long revisionId, String stage, List<Item> items) {
		for (int index = 0; index < items.size(); index++) {
			Item item = items.get(index);
			jdbc.update("insert into sale_revision_item "
				+ "(revision_id, stage, position, menu_id, name, price, quantity, option_ids) "
				+ "values (?, ?, ?, ?, ?, ?, ?, ?)",
				revisionId, stage, index + 1, item.menuId(), item.name(), item.price(),
				item.quantity(), item.optionIds());
		}
	}

	private Map<RevisionKey, Integer> quantitiesByVariant(List<RevisionItem> items) {
		var quantities = new LinkedHashMap<RevisionKey, Integer>();
		for (RevisionItem item : items)
			quantities.merge(new RevisionKey(item.menuId(), item.name(), item.price(),
				item.optionIds()), item.quantity(), Integer::sum);
		return quantities;
	}

	private List<RevisionChange> changes(List<RevisionItem> before, List<RevisionItem> after) {
		var beforeQuantities = quantitiesByVariant(before);
		var afterQuantities = quantitiesByVariant(after);
		var keys = new LinkedHashSet<RevisionKey>();
		keys.addAll(beforeQuantities.keySet());
		keys.addAll(afterQuantities.keySet());
		var changes = new ArrayList<RevisionChange>();
		for (RevisionKey key : keys) {
			int quantityChange = afterQuantities.getOrDefault(key, 0)
				- beforeQuantities.getOrDefault(key, 0);
			if (quantityChange == 0)
				continue;
			long amount = Math.multiplyExact((long)key.price(), quantityChange);
			String amountText = (quantityChange > 0 ? "+" : "−")
				+ String.format("%,d", Math.abs(amount)) + "원";
			changes.add(new RevisionChange(quantityChange > 0, key.name(),
				Math.abs(quantityChange), amount, amountText));
		}
		return changes;
	}

	private List<Revision> revisions(UUID id) {
		return jdbc.query("select id, revision_number, revised_at, before_total, after_total "
				+ "from sale_revision where sale_id = ? order by revision_number desc",
			(rs, row) -> {
				long revisionId = rs.getLong("id");
				List<StagedItem> snapshots = jdbc.query("select stage, menu_id, name, price, quantity, option_ids "
						+ "from sale_revision_item where revision_id = ? order by stage, position",
					(line, index) -> new StagedItem(line.getString("stage"),
						new RevisionItem(line.getLong("menu_id"), line.getString("name"),
							line.getInt("price"), line.getInt("quantity"), line.getString("option_ids"))),
					revisionId);
				long beforeTotal = rs.getLong("before_total");
				long afterTotal = rs.getLong("after_total");
				long difference = Math.subtractExact(afterTotal, beforeTotal);
				String differenceText = difference > 0
					? "추가로 받을 금액: " + String.format("%,d", difference) + "원"
					: difference < 0 ? "돌려줄 금액: " + String.format("%,d", -difference) + "원"
						: "차액 없음";
				List<RevisionItem> beforeItems = snapshots.stream()
					.filter(item -> item.stage().equals("BEFORE"))
					.map(StagedItem::item).toList();
				List<RevisionItem> afterItems = snapshots.stream()
					.filter(item -> item.stage().equals("AFTER"))
					.map(StagedItem::item).toList();
				return new Revision(rs.getInt("revision_number"),
					rs.getTimestamp("revised_at").toInstant()
						.atZone(ZoneId.of("Asia/Seoul")).format(REVISION_TIME),
					beforeTotal, afterTotal, difference, differenceText,
					beforeItems, afterItems, changes(beforeItems, afterItems));
			}, id.toString());
	}

	private List<Item> lines(UUID id) {
		return jdbc.query("select id, menu_id, name, price, quantity, option_ids from sale_line where sale_id = ? order by id",
			(rs, row) -> new Item(rs.getLong("id"), rs.getLong("menu_id"), rs.getString("name"),
				rs.getInt("price"), rs.getInt("quantity"), rs.getString("option_ids")), id.toString());
	}

	@Transactional
	public void delete(UUID id) {
		lockedCookingOrder(id);
		inventory.releaseReservation(id);
		jdbc.update("delete from sale_line where sale_id = ?", id.toString());
		jdbc.update("delete from sale where id = ?", id.toString());
	}

	private long lockedCookingOrder(UUID id) {
		return lockedOrder(id, SaleStatus.COOKING);
	}

	private long lockedOrder(UUID id, SaleStatus... allowedStatuses) {
		Long sessionId = jdbc.query("select session_id from sale where id = ?",
			(rs, row) -> rs.getLong("session_id"), id.toString())
			.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("주문을 찾을 수 없습니다."));
		if (camps.lockSession(sessionId).closed())
			throw new IllegalArgumentException("종료된 영업의 주문 상태는 변경할 수 없습니다.");
		String status = jdbc.queryForObject("select status from sale where id = ? for update",
			String.class, id.toString());
		if (!java.util.Arrays.asList(allowedStatuses).contains(SaleStatus.valueOf(status)))
			throw new IllegalArgumentException("주문 상태가 변경되었습니다. 목록을 다시 확인해주세요.");
		return sessionId;
	}
}
