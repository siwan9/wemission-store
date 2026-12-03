package com.wemission.campstore.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.ordering.application.CampService;
import com.wemission.campstore.ordering.application.KitchenService;
import com.wemission.campstore.ordering.application.OrderService;
import com.wemission.campstore.ordering.application.StoreQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StoreControllerSalesTests {
	private final CampService camps = mock(CampService.class);
	private final StoreQueryService queries = mock(StoreQueryService.class);
	private final StoreController controller = new StoreController(camps, queries, mock(OrderService.class),
		mock(MenuService.class), mock(KitchenService.class));

	@Test
	void salesTabShowsEmptyStateWhenNoBusinessHasSales() {
		when(queries.salesSessions()).thenReturn(List.of());

		assertThat(controller.sales(null, new ExtendedModelMap())).isEqualTo("sales-empty");
	}

	@Test
	void salesTabShowsSelectedBusinessSales() {
		var camp = new CampService.Camp(1, "2026년 겨울 캠프", 2026, CampService.Season.WINTER);
		var round = new CampService.Round(2, camp.id(), "1차 캠프");
		var business = new CampService.Session(3, round.id(), 1, LocalDate.of(2026, 12, 2), true);
		var salesSession = new StoreQueryService.SalesSession(business.id(), camp.name(), round.name(),
			business.dayNumber(), business.date());
		var dashboard = new StoreQueryService.Dashboard(BigDecimal.valueOf(1000), 1, 1,
			BigDecimal.valueOf(1000), BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of());
		when(queries.salesSessions()).thenReturn(List.of(salesSession));
		when(camps.session(business.id())).thenReturn(business);
		when(camps.round(round.id())).thenReturn(round);
		when(camps.camp(camp.id())).thenReturn(camp);
		when(queries.dashboard(business.id())).thenReturn(dashboard);
		var model = new ExtendedModelMap();

		assertThat(controller.sales(business.id(), model)).isEqualTo("dashboard");
		assertThat(model.get("businessSession")).isEqualTo(business);
		assertThat(model.get("salesSessions")).isEqualTo(List.of(salesSession));
		assertThat(model.get("total")).isEqualTo(BigDecimal.valueOf(1000));
	}
}
