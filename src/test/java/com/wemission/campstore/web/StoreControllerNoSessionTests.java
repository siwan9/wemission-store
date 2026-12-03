package com.wemission.campstore.web;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.ordering.application.CampService;
import com.wemission.campstore.ordering.application.KitchenService;
import com.wemission.campstore.ordering.application.OrderService;
import com.wemission.campstore.ordering.application.StoreQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StoreControllerNoSessionTests {
	private final CampService camps = mock(CampService.class);
	private final StoreQueryService queries = mock(StoreQueryService.class);
	private final OrderService orders = mock(OrderService.class);
	private final MenuService menus = mock(MenuService.class);
	private final KitchenService kitchen = mock(KitchenService.class);
	private final StoreController controller = new StoreController(camps, queries, orders, menus, kitchen);

	@Test
	void orderTabOpensCampEditorWithoutActiveBusiness() {
		var camp = new CampService.Camp(1, "2026 겨울 캠프", 2026, CampService.Season.WINTER);
		var round = new CampService.Round(10, camp.id(), "1차 캠프");
		var planned = new CampService.Session(100, round.id(), 1, null, false);
		when(camps.camps()).thenReturn(List.of(camp));
		when(camps.latestActiveSessionId()).thenReturn(null);
		when(camps.rounds(camp.id())).thenReturn(List.of(round));
		when(camps.sessions(round.id())).thenReturn(List.of(planned));

		assertThat(controller.workspaceOrder(new MockHttpSession()))
			.isEqualTo("redirect:/sessions/100/orders?manage=true");
	}

	@Test
	void plannedBusinessShowsEditorButDoesNotLoadOrders() {
		var camp = new CampService.Camp(1, "2026 겨울 캠프", 2026, CampService.Season.WINTER);
		var round = new CampService.Round(10, camp.id(), "1차 캠프");
		var planned = new CampService.Session(100, round.id(), 1, null, false);
		var category = new MenuService.Category(20, "음료");
		var water = new MenuService.MenuItem(30, "물", 1000, true, category.id());
		var coffee = new MenuService.MenuItem(31, "커피", 2000, true, category.id());
		when(camps.session(planned.id())).thenReturn(planned);
		when(camps.round(round.id())).thenReturn(round);
		when(camps.camp(camp.id())).thenReturn(camp);
		when(camps.camps()).thenReturn(List.of(camp));
		when(menus.groups())
			.thenReturn(List.of(new MenuService.MenuGroup(category, List.of(water, coffee))));
		var model = new ExtendedModelMap();

		assertThat(controller.orderPage(planned.id(), null, true, model, new MockHttpSession()))
			.isEqualTo("order");
		assertThat(model.get("acceptingOrders")).isEqualTo(false);
		assertThat((List<?>) model.get("orders")).isEmpty();
		var menuGroups = (List<?>) model.get("menuGroups");
		assertThat(menuGroups).hasSize(1);
		assertThat(((MenuService.MenuGroup) menuGroups.get(0)).menus()).containsExactly(water, coffee);
		verifyNoInteractions(kitchen, orders);
	}
}
