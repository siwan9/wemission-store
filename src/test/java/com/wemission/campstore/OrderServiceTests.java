package com.wemission.campstore;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import com.wemission.campstore.ordering.application.CampService;
import com.wemission.campstore.ordering.application.KitchenService;
import com.wemission.campstore.ordering.application.OrderService;
import com.wemission.campstore.ordering.application.StoreQueryService;
import com.wemission.campstore.ordering.domain.PaymentMethod;
import com.wemission.campstore.ordering.domain.SaleStatus;
import com.wemission.campstore.ordering.infrastructure.StoreRepository;
import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.web.ReceiptService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "STORE_PIN=123456")
@Import(TestcontainersConfiguration.class)
@Transactional
class OrderServiceTests {
	@PersistenceContext
	EntityManager em;
	@Autowired
	CampService camps;
	@Autowired
	StoreQueryService queries;
	@Autowired
	OrderService orders;
	@Autowired
	KitchenService kitchen;
	@Autowired
	StoreRepository repository;
	@Autowired
	MenuService menus;
	@Autowired
	ReceiptService receipts;

	@BeforeEach
	void setReceiptAccount() {
		camps.updateReceiptAccount("국민은행", "123-456", "위미션");
	}

	@Test
	void sessionCannotStartWithoutReceiptAccount() {
		camps.updateReceiptAccount("", "", "");
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		long sessionId = camps.sessions(camps.rounds(campId).get(0).id()).get(0).id();

		var error = assertThrows(IllegalArgumentException.class, () -> camps.startSession(sessionId));
		assertEquals("기본 영수증 계좌 정보를 먼저 입력해주세요.", error.getMessage());
		assertTrue(!camps.session(sessionId).started());
	}

	@Test
	void orderHistoryIncludesCancelledOrdersAndStartedSessionsWithoutSales() {
		long sessionId = openSession();
		assertTrue(queries.orderSessions().stream().anyMatch(session -> session.id() == sessionId));

		var menu = repository.menus().get(0);
		var token = UUID.randomUUID();
		orders.placeItems(token, sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 1, java.util.List.of())));
		kitchen.cancelFromSession(token, sessionId);
		orders.placeItems(UUID.randomUUID(), sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 1, java.util.List.of())),
			PaymentMethod.CASH, false, "포장 요청");

		var history = receipts.summaries(sessionId);
		assertEquals(2, history.size());
		assertEquals("취소", history.get(1).status());
		assertEquals(menu.name(), history.get(1).items().get(0).name());
		assertEquals(1, receipts.page(sessionId, 1, true).totalCount());
		assertEquals("포장 요청", receipts.page(sessionId, 1, true).orders().get(0).memo());
	}

	@Test
	void duplicateSubmissionIsRecordedOnceAndUsesServerPrice() {
		long sessionId = openSession();
		var token = UUID.randomUUID();
		var menu = repository.menus().get(0);
		orders.place(token, sessionId, Map.of(menu.id(), 2));
		orders.place(token, sessionId, Map.of(menu.id(), 2));
		kitchen.changeStatus(token, SaleStatus.COMPLETED);
		kitchen.changeStatus(token, SaleStatus.PICKED_UP);
		em.flush();
		em.clear();
		assertTrue(repository.findSale(token).isPresent());
		assertEquals(1L, queries.dashboard(sessionId).count());
		assertEquals(0, queries.dashboard(sessionId).rows().get(0).amount()
			.compareTo(BigDecimal.valueOf(menu.price() * 2L)));
		assertEquals(menu.price() * 2L, repository.findSale(token).orElseThrow().getTotal());
		assertEquals(PaymentMethod.ACCOUNT_TRANSFER,
			repository.findSale(token).orElseThrow().getPaymentMethod());
		assertEquals(0, queries.dashboard(sessionId).accountTransfer()
			.compareTo(BigDecimal.valueOf(menu.price() * 2L)));
		assertEquals(0, queries.dashboard(sessionId).cash().signum());
		em.createNativeQuery("update sale set payment_method = 'UNSPECIFIED' where id = :id")
			.setParameter("id", token.toString()).executeUpdate();
		assertEquals(0, queries.dashboard(sessionId).unspecified()
			.compareTo(BigDecimal.valueOf(menu.price() * 2L)));
	}

	@Test
	void selectedCashPaymentMethodIsSavedWithOrder() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		var token = UUID.randomUUID();
		orders.placeItems(token, sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 1, java.util.List.of())),
			PaymentMethod.CASH, false, "  포장해서 전달  ");
		kitchen.changeStatus(token, SaleStatus.COMPLETED);
		kitchen.changeStatus(token, SaleStatus.PICKED_UP);
		em.flush();
		em.clear();

		assertEquals(PaymentMethod.CASH,
			repository.findSale(token).orElseThrow().getPaymentMethod());
		assertEquals(PaymentMethod.CASH,
			kitchen.orders(sessionId, SaleStatus.PICKED_UP).get(0).paymentMethod());
		assertEquals("포장해서 전달", repository.findSale(token).orElseThrow().getMemo());
		assertEquals("포장해서 전달", kitchen.orders(sessionId, SaleStatus.PICKED_UP).get(0).memo());
		assertEquals(0, queries.dashboard(sessionId).cash()
			.compareTo(BigDecimal.valueOf(menu.price())));
		assertEquals(0, queries.dashboard(sessionId).accountTransfer().signum());
	}

	@Test
	void salesViewsAndExportCountOnlyPickedUpOrders() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		UUID cooking = UUID.randomUUID();
		UUID completed = UUID.randomUUID();
		UUID pickedUp = UUID.randomUUID();
		UUID cancelled = UUID.randomUUID();
		var item = List.of(new OrderService.OrderItem(menu.id(), 1, List.of()));
		orders.placeItems(cooking, sessionId, item, PaymentMethod.CASH, false);
		orders.placeItems(completed, sessionId, item, PaymentMethod.CASH, false);
		orders.placeItems(pickedUp, sessionId, item, PaymentMethod.ACCOUNT_TRANSFER, false);
		orders.placeItems(cancelled, sessionId, item, PaymentMethod.CASH, false);
		kitchen.changeStatus(completed, SaleStatus.COMPLETED);
		kitchen.changeStatus(pickedUp, SaleStatus.COMPLETED);
		kitchen.changeStatus(pickedUp, SaleStatus.PICKED_UP);
		kitchen.changeStatus(cancelled, SaleStatus.CANCELLED);

		var sales = queries.dashboard(sessionId);
		assertEquals(1, sales.count());
		assertEquals(menu.price(), sales.total().longValueExact());
		assertEquals(menu.price(), sales.accountTransfer().longValueExact());
		assertEquals(0, sales.cash().longValueExact());
		assertEquals(1, sales.quantity());
		assertEquals(1, sales.rows().size());
		assertEquals(1, sales.hours().stream().mapToLong(StoreQueryService.HourlySales::count).sum());
		assertTrue(queries.salesSessions().stream().anyMatch(session -> session.id() == sessionId));
		assertEquals(1, queries.salesExport(sessionId).lines().size());

		kitchen.changeStatus(pickedUp, SaleStatus.COMPLETED);
		assertEquals(0, queries.dashboard(sessionId).count());
		assertTrue(queries.salesSessions().stream().noneMatch(session -> session.id() == sessionId));
		assertTrue(queries.salesLines(sessionId).isEmpty());
	}

	@Test
	void receiptAccountAppliesToNewCampsAndExistingReceiptsKeepTheirSnapshot() {
		camps.updateReceiptAccount("국민은행", "123-456", "위미션");
		camps.createCamp(2026, CampService.Season.SUMMER);
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		var token = UUID.randomUUID();
		orders.placeItems(token, sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 1, java.util.List.of())));

		assertEquals("국민은행 123-456 · 위미션", camps.receiptAccountInfo());
		camps.updateReceiptAccount("신한은행", "999-000", "캠프");
		String receiptAccount = (String)em.createNativeQuery(
			"select receipt_account_info from sale where id = :id")
			.setParameter("id", token.toString()).getSingleResult();
		assertEquals("국민은행 123-456 · 위미션", receiptAccount);
		assertEquals("신한은행 999-000 · 캠프", camps.receiptAccountInfo());
	}

	@Test
	void menuCanBePlacedAsPickedUpImmediately() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		var token = UUID.randomUUID();

		orders.placeItems(token, sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 1, java.util.List.of())),
			PaymentMethod.CASH, true);

		assertEquals(1, kitchen.orders(sessionId, SaleStatus.PICKED_UP).size());
		assertTrue(kitchen.orders(sessionId, SaleStatus.COOKING).isEmpty());
	}

	@Test
	void managedStockFollowsOrderRevisionAndCancellation() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		em.createNativeQuery("update menu set stock_managed = true, stock_quantity = 3 where id = :menuId")
			.setParameter("menuId", menu.id()).executeUpdate();
		var token = UUID.randomUUID();
		orders.placeItems(token, sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 2, java.util.List.of())));
		assertEquals(1, stockQuantity(menu.id()));

		long lineId = kitchen.orders(sessionId, SaleStatus.COOKING).get(0).items().get(0).lineId();
		kitchen.reviseCart(token, sessionId,
			java.util.List.of(new KitchenService.CartItem(lineId, menu.id(), 3, java.util.List.of())));
		assertEquals(0, stockQuantity(menu.id()));

		kitchen.cancelFromSession(token, sessionId);
		assertEquals(3, stockQuantity(menu.id()));
		kitchen.changeStatus(token, SaleStatus.COOKING);
		assertEquals(0, stockQuantity(menu.id()));
	}

	@Test
	void insufficientManagedStockRejectsOrder() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		em.createNativeQuery("update menu set stock_managed = true, stock_quantity = 1 where id = :menuId")
			.setParameter("menuId", menu.id()).executeUpdate();
		var token = UUID.randomUUID();

		assertThrows(IllegalArgumentException.class, () -> orders.placeItems(token, sessionId,
			java.util.List.of(new OrderService.OrderItem(menu.id(), 2, java.util.List.of()))));
		assertEquals(1, stockQuantity(menu.id()));
	}

	@Test
	void confirmedShortageKeepsStockAtZeroAndCancellationRestoresOnlyReservedStock() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		em.createNativeQuery("update menu set stock_managed = true, stock_quantity = 2 where id = :menuId")
			.setParameter("menuId", menu.id()).executeUpdate();
		UUID token = UUID.randomUUID();

		orders.placeItems(token, sessionId,
			List.of(new OrderService.OrderItem(menu.id(), 3, List.of())),
			PaymentMethod.ACCOUNT_TRANSFER, false, "", true);
		assertEquals(0, stockQuantity(menu.id()));
		assertEquals(2, ((Number)em.createNativeQuery(
			"select quantity from sale_inventory where sale_id = :saleId and menu_id = :menuId")
			.setParameter("saleId", token.toString()).setParameter("menuId", menu.id())
			.getSingleResult()).intValue());

		kitchen.cancelFromSession(token, sessionId);
		assertEquals(2, stockQuantity(menu.id()));
		em.createNativeQuery("update menu set stock_quantity = 0 where id = :menuId")
			.setParameter("menuId", menu.id()).executeUpdate();
		UUID zeroStockOrder = UUID.randomUUID();
		orders.placeItems(zeroStockOrder, sessionId,
			List.of(new OrderService.OrderItem(menu.id(), 1, List.of())),
			PaymentMethod.ACCOUNT_TRANSFER, false, "", true);
		assertEquals(0, stockQuantity(menu.id()));
		assertEquals(0, ((Number)em.createNativeQuery(
			"select count(*) from sale_inventory where sale_id = :saleId")
			.setParameter("saleId", zeroStockOrder.toString()).getSingleResult()).intValue());
	}

	private int stockQuantity(long menuId) {
		return ((Number)em.createNativeQuery("select stock_quantity from menu where id = :menuId")
			.setParameter("menuId", menuId).getSingleResult()).intValue();
	}

	@Test
	void repeatedOptionAddsItsPriceAndCountToTheOrder() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		menus.addOption(menu.id(), "샷 추가", 500);
		long optionId = menus.options(menu.id()).stream()
			.filter(option -> option.name().equals("샷 추가"))
			.findFirst().orElseThrow().id();
		var token = UUID.randomUUID();
		orders.place(token, sessionId, Map.of(menu.id(), 2),
			Map.of(menu.id(), java.util.List.of(optionId, optionId, optionId)));
		em.flush();
		em.clear();

		assertEquals((menu.price() + 1500L) * 2,
			repository.findSale(token).orElseThrow().getTotal());
		assertTrue(kitchen.orders(sessionId, SaleStatus.COOKING).get(0).items().get(0)
			.name().contains("샷 추가 ×3"));
	}

	@Test
	void sameMenuWithDifferentOptionsCreatesSeparateOrderLines() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		menus.addOption(menu.id(), "샷 추가", 500);
		long optionId = menus.options(menu.id()).get(0).id();
		var token = UUID.randomUUID();
		orders.placeItems(token, sessionId, java.util.List.of(
			new OrderService.OrderItem(menu.id(), 1, java.util.List.of()),
			new OrderService.OrderItem(menu.id(), 1, java.util.List.of(optionId)),
			new OrderService.OrderItem(menu.id(), 1, java.util.List.of(optionId))));
		em.flush();
		em.clear();

		var items = kitchen.orders(sessionId, SaleStatus.COOKING).get(0).items();
		assertEquals(2, items.size());
		assertEquals((long)menu.price() * 3 + 1000,
			repository.findSale(token).orElseThrow().getTotal());
		assertTrue(items.stream().anyMatch(item -> item.name().contains("샷 추가") && item.quantity() == 2));
		assertTrue(items.stream().anyMatch(item -> item.name().equals(menu.name()) && item.quantity() == 1));

		var plain = items.stream().filter(item -> item.name().equals(menu.name())).findFirst().orElseThrow();
		var withShot = items.stream().filter(item -> item.name().contains("샷 추가")).findFirst().orElseThrow();
		kitchen.reviseLines(token, Map.of(plain.lineId(), 1, withShot.lineId(), 3), null, 0);
		em.clear();
		assertEquals((long)menu.price() * 4 + 1500,
			repository.findSale(token).orElseThrow().getTotal());
		var updatedOrder = kitchen.orders(sessionId, SaleStatus.COOKING).get(0);
		assertEquals(2, updatedOrder.items().size());
		assertEquals(1, updatedOrder.revisions().size());
		assertEquals(2, updatedOrder.revisions().get(0).beforeItems().size());
		assertTrue(updatedOrder.revisions().get(0).afterItems().stream()
			.anyMatch(item -> item.name().contains("샷 추가") && item.quantity() == 3));
		assertEquals(1, updatedOrder.revisions().get(0).changes().size());
		assertEquals(menu.price() + 500L,
			updatedOrder.revisions().get(0).changes().get(0).amount());
	}

	@Test
	void cartRevisionKeepsOriginalOptionsAndAddsNewMenu() {
		long sessionId = openSession();
		var original = repository.menus().get(0);
		var added = repository.menus().get(1);
		menus.addOption(original.id(), "샷 추가", 500);
		long optionId = menus.options(original.id()).get(0).id();
		var token = UUID.randomUUID();
		orders.placeItems(token, sessionId, java.util.List.of(
			new OrderService.OrderItem(original.id(), 1, java.util.List.of(optionId))));
		em.flush();
		em.clear();
		var originalLine = kitchen.orders(sessionId, SaleStatus.COOKING).get(0).items().get(0);

		long difference = kitchen.reviseCart(token, sessionId, java.util.List.of(
			new KitchenService.CartItem(originalLine.lineId(), original.id(), 2,
				java.util.List.of(optionId)),
			new KitchenService.CartItem(null, added.id(), 1, java.util.List.of())), "추가 요청");
		em.clear();

		assertEquals(original.price() + 500L + added.price(), difference);
		assertEquals((original.price() + 500L) * 2 + added.price(),
			repository.findSale(token).orElseThrow().getTotal());
		assertEquals("추가 요청", kitchen.orders(sessionId, SaleStatus.COOKING).get(0).memo());
		var revised = kitchen.orders(sessionId, SaleStatus.COOKING).get(0).items();
		assertEquals(2, revised.size());
		assertTrue(revised.stream().anyMatch(item -> item.name().contains("샷 추가")
			&& item.quantity() == 2 && item.optionIds().equals(String.valueOf(optionId))));
		var revision = kitchen.orders(sessionId, SaleStatus.COOKING).get(0).revisions().get(0);
		assertEquals(1, revision.number());
		assertEquals(original.price() + 500L, revision.beforeTotal());
		assertEquals((original.price() + 500L) * 2 + added.price(), revision.afterTotal());
		assertEquals(1, revision.beforeItems().size());
		assertEquals(2, revision.afterItems().size());
		assertEquals(String.valueOf(optionId), revision.beforeItems().get(0).optionIds());
		assertEquals(2, revision.changes().size());
		assertTrue(revision.changes().stream().allMatch(KitchenService.RevisionChange::added));
	}

	@Test
	void closedSessionRejectsOrders() {
		long sessionId = openSession();
		camps.closeSession(sessionId);
		assertTrue(camps.session(sessionId).closed());
		assertThrows(IllegalArgumentException.class,
			() -> orders.place(UUID.randomUUID(), sessionId, Map.of(1L, 1)));
	}

	@Test
	void invalidQuantityDoesNotCreateSale() {
		long sessionId = openSession();
		var token = UUID.randomUUID();
		assertThrows(IllegalArgumentException.class,
			() -> orders.place(token, sessionId, Map.of(1L, 100)));
		assertTrue(repository.findSale(token).isEmpty());
	}

	@Test
	void campStartsWithThreeRoundsAndThreePlannedDaysEach() {
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		assertEquals("2026년 겨울 캠프", camps.camp(campId).name());
		assertEquals(2026, camps.camp(campId).year());
		assertThrows(IllegalArgumentException.class,
			() -> camps.createCamp(2026, CampService.Season.WINTER));
		var rounds = camps.rounds(campId);
		assertEquals(3, rounds.size());
		assertEquals("1차 캠프", rounds.get(0).name());
		assertEquals("2차 캠프", rounds.get(1).name());
		assertEquals("3차 캠프", rounds.get(2).name());
		for (var round : rounds) {
			assertEquals(3, camps.sessions(round.id()).size());
			assertTrue(camps.sessions(round.id()).stream().noneMatch(CampService.Session::started));
		}

		long roundId = rounds.get(0).id();
		long first = camps.sessions(roundId).get(0).id();
		long second = camps.sessions(roundId).get(1).id();
		long third = camps.sessions(roundId).get(2).id();
		assertEquals(third, camps.startSession(third));
		assertThrows(IllegalArgumentException.class, () -> camps.startSession(first));
		camps.closeSession(third);
		assertEquals(first, camps.startSession(first));
		assertTrue(camps.session(first).started());
		camps.closeSession(first);
		assertEquals(second, camps.startSession(second));
		assertTrue(camps.session(third).started());
		assertEquals(2, camps.session(second).dayNumber());
	}

	@Test
	void revisedAndCancelledOrderChangesSalesAndKitchenState() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		UUID token = UUID.randomUUID();
		assertEquals(1, orders.place(token, sessionId, Map.of(menu.id(), 1)));
		em.flush();
		em.clear();

		kitchen.revise(token, Map.of(menu.id(), 2));
		assertEquals(0, queries.dashboard(sessionId).total().longValueExact());
		assertEquals(1, kitchen.orders(sessionId, SaleStatus.COOKING).size());

		kitchen.changeStatus(token, SaleStatus.CANCELLED);
		assertEquals(0, queries.dashboard(sessionId).count());
		assertEquals(1, kitchen.orders(sessionId, SaleStatus.CANCELLED).size());
		var revision = kitchen.orders(sessionId, SaleStatus.CANCELLED).get(0).revisions().get(0);
		assertEquals(1, revision.beforeItems().get(0).quantity());
		assertEquals(2, revision.afterItems().get(0).quantity());
	}

	@Test
	void completedAndCancelledOrdersCanReturnToCookingWhileSessionIsOpen() {
		long sessionId = openSession();
		var menu = repository.menus().get(0);
		UUID token = UUID.randomUUID();
		orders.place(token, sessionId, Map.of(menu.id(), 1));

		kitchen.changeStatus(token, SaleStatus.COMPLETED);
		assertEquals(1, kitchen.orders(sessionId, SaleStatus.COMPLETED).size());
		kitchen.changeStatus(token, SaleStatus.COOKING);
		assertEquals(1, kitchen.orders(sessionId, SaleStatus.COOKING).size());

		kitchen.changeStatus(token, SaleStatus.CANCELLED);
		assertEquals(0, queries.dashboard(sessionId).count());
		kitchen.changeStatus(token, SaleStatus.COOKING);
		assertEquals(0, queries.dashboard(sessionId).count());
		assertEquals(1, kitchen.orders(sessionId, SaleStatus.COOKING).size());
		assertThrows(IllegalArgumentException.class,
			() -> kitchen.changeStatus(token, SaleStatus.COOKING));

		kitchen.changeStatus(token, SaleStatus.COMPLETED);
		camps.closeSession(sessionId);
		assertThrows(IllegalArgumentException.class,
			() -> kitchen.changeStatus(token, SaleStatus.COOKING));
	}

	@Test
	void displayNumbersFollowCurrentOrderStatuses() {
		long sessionId = openSession();
		long menuId = repository.menus().get(0).id();
		UUID cookingOrder = UUID.randomUUID();
		UUID completedOrder = UUID.randomUUID();
		UUID cancelledOrder = UUID.randomUUID();
		orders.place(cookingOrder, sessionId, Map.of(menuId, 1));
		orders.place(completedOrder, sessionId, Map.of(menuId, 1));
		orders.place(cancelledOrder, sessionId, Map.of(menuId, 1));
		kitchen.changeStatus(completedOrder, SaleStatus.COMPLETED);
		kitchen.changeStatus(cancelledOrder, SaleStatus.CANCELLED);

		assertEquals(java.util.List.of(1), kitchen.orderNumbers(sessionId, SaleStatus.COOKING));
		assertEquals(java.util.List.of(2), kitchen.orderNumbers(sessionId, SaleStatus.COMPLETED));
		kitchen.changeStatus(completedOrder, SaleStatus.PICKED_UP);
		assertTrue(kitchen.orderNumbers(sessionId, SaleStatus.COMPLETED).isEmpty());
		assertEquals(java.util.List.of(2), kitchen.orderNumbers(sessionId, SaleStatus.PICKED_UP));
		assertEquals(1, queries.dashboard(sessionId).count());
		kitchen.changeStatus(completedOrder, SaleStatus.COMPLETED);
		assertEquals(0, queries.dashboard(sessionId).count());
		assertEquals(java.util.List.of(2), kitchen.orderNumbers(sessionId, SaleStatus.COMPLETED));

		kitchen.changeStatus(cancelledOrder, SaleStatus.COOKING);
		assertEquals(java.util.List.of(1, 3), kitchen.orderNumbers(sessionId, SaleStatus.COOKING));
	}

	@Test
	void pickupRequiresCompletedOrderAndCanOnlyReturnToCompleted() {
		long sessionId = openSession();
		UUID token = UUID.randomUUID();
		orders.place(token, sessionId, Map.of(repository.menus().get(0).id(), 1));

		assertThrows(IllegalArgumentException.class,
			() -> kitchen.changeStatus(token, SaleStatus.PICKED_UP));
		kitchen.changeStatus(token, SaleStatus.COMPLETED);
		kitchen.changeStatus(token, SaleStatus.PICKED_UP);
		assertThrows(IllegalArgumentException.class,
			() -> kitchen.changeStatus(token, SaleStatus.COOKING));
		kitchen.changeStatus(token, SaleStatus.COMPLETED);
		assertEquals(1, kitchen.orders(sessionId, SaleStatus.COMPLETED).size());
	}

	@Test
	void revisionCanReplaceMenusAndDeleteEntireOrder() {
		long sessionId = openSession();
		var available = repository.menus();
		var original = available.get(0);
		var added = available.get(1);
		UUID token = UUID.randomUUID();
		orders.place(token, sessionId, Map.of(original.id(), 1));
		em.flush();
		em.clear();

		kitchen.revise(token, Map.of(original.id(), 0, added.id(), 2));
		var revised = kitchen.orders(sessionId, SaleStatus.COOKING).get(0);
		assertEquals(1, revised.items().size());
		assertEquals(added.id(), revised.items().get(0).menuId());
		assertEquals(0, queries.dashboard(sessionId).total().longValueExact());
		assertEquals(2, revised.revisions().get(0).changes().size());
		assertTrue(revised.revisions().get(0).changes().stream().anyMatch(change -> !change.added()
			&& change.name().equals(original.name()) && change.amount() == -original.price()));
		assertTrue(revised.revisions().get(0).changes().stream().anyMatch(change -> change.added()
			&& change.name().equals(added.name()) && change.amount() == 2L * added.price()));

		kitchen.delete(token);
		assertTrue(kitchen.orders(sessionId, SaleStatus.COOKING).isEmpty());
		assertEquals(0, queries.dashboard(sessionId).count());
	}

	private long openSession() {
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		long roundId = camps.rounds(campId).get(0).id();
		return camps.startSession(camps.sessions(roundId).get(0).id());
	}
}
