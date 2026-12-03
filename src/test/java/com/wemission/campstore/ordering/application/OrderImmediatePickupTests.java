package com.wemission.campstore.ordering.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.catalog.application.InventoryService;
import com.wemission.campstore.catalog.domain.Menu;
import com.wemission.campstore.ordering.domain.BusinessDay;
import com.wemission.campstore.ordering.domain.PaymentMethod;
import com.wemission.campstore.ordering.domain.Sale;
import com.wemission.campstore.ordering.domain.SaleStatus;
import com.wemission.campstore.ordering.infrastructure.StoreRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderImmediatePickupTests {
	private final StoreRepository repository = mock(StoreRepository.class);
	private final CampService camps = mock(CampService.class);
	private final MenuService menus = mock(MenuService.class);
	private final InventoryService inventory = mock(InventoryService.class);
	private final OrderService orders = new OrderService(repository, camps, menus, inventory);

	@Test
	void checkedOrderStartsPickedUp() {
		var token = UUID.randomUUID();
		prepareOrder(token);

		orders.placeItems(token, 10, List.of(
			new OrderService.OrderItem(1, 1, List.of()),
			new OrderService.OrderItem(2, 1, List.of())), PaymentMethod.CASH, true, "  포장해서 전달  ");

		var saved = org.mockito.ArgumentCaptor.forClass(Sale.class);
		verify(repository).save(saved.capture());
		assertThat(ReflectionTestUtils.getField(saved.getValue(), "status"))
			.isEqualTo(SaleStatus.PICKED_UP);
		assertThat(ReflectionTestUtils.getField(saved.getValue(), "receiptAccountInfo"))
			.isEqualTo("국민은행 1234 · 위미션");
		assertThat(saved.getValue().getMemo()).isEqualTo("포장해서 전달");
		verify(inventory).syncReservation(token, java.util.Map.of(1L, 1, 2L, 1));
	}

	@Test
	void cookingMenuCanAlsoBePickedUpWhenStaffChecksIt() {
		var token = UUID.randomUUID();
		prepareOrder(token);

		orders.placeItems(token, 10, List.of(
			new OrderService.OrderItem(1, 1, List.of()),
			new OrderService.OrderItem(2, 1, List.of())), PaymentMethod.CASH, true);

		var saved = org.mockito.ArgumentCaptor.forClass(Sale.class);
		verify(repository).save(saved.capture());
		assertThat(ReflectionTestUtils.getField(saved.getValue(), "status"))
			.isEqualTo(SaleStatus.PICKED_UP);
	}

	@Test
	void uncheckedOrderStillStartsCooking() {
		var token = UUID.randomUUID();
		prepareOrder(token);

		orders.placeItems(token, 10, List.of(
			new OrderService.OrderItem(1, 1, List.of())), PaymentMethod.CASH, false);

		var saved = org.mockito.ArgumentCaptor.forClass(Sale.class);
		verify(repository).save(saved.capture());
		assertThat(ReflectionTestUtils.getField(saved.getValue(), "status"))
			.isEqualTo(SaleStatus.COOKING);
	}

	private void prepareOrder(UUID token) {
		var date = LocalDate.of(2026, 12, 2);
		when(camps.lockSession(10)).thenReturn(new CampService.Session(10, 20, 1, date, false));
		when(camps.receiptAccountInfo()).thenReturn("국민은행 1234 · 위미션");
		when(repository.findSale(token)).thenReturn(Optional.empty());
		when(repository.lockDay(date)).thenReturn(mock(BusinessDay.class));
		when(repository.menusForSession(10)).thenReturn(List.of(
			new Menu(1, "생수", 1000), new Menu(2, "과자", 2000)));
		when(repository.nextOrderNumber(10)).thenReturn(1);
		when(menus.options(1)).thenReturn(List.of());
		when(menus.options(2)).thenReturn(List.of());
	}
}
