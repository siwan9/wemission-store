package com.wemission.campstore;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.ordering.application.CampService;
import com.wemission.campstore.ordering.application.OrderService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "STORE_PIN=123456")
@Import(TestcontainersConfiguration.class)
@Transactional
class MenuConfigurationTests {
	@Autowired
	CampService camps;
	@Autowired
	MenuService menus;
	@Autowired
	OrderService orders;
	@Autowired
	JdbcTemplate jdbc;
	@PersistenceContext
	EntityManager em;

	@BeforeEach
	void setReceiptAccount() {
		camps.updateReceiptAccount("국민은행", "123-456", "위미션");
	}

	@Test
	void sharedMenusAppearInEveryBusinessSessionAndPastOrderKeepsItsSnapshot() {
		long summer = camps.createCamp(2026, CampService.Season.SUMMER);
		long winter = camps.createCamp(2026, CampService.Season.WINTER);
		long summerSession = camps.startSession(camps.sessions(camps.rounds(summer).get(0).id()).get(0).id());
		long winterSession = camps.sessions(camps.rounds(winter).get(0).id()).get(0).id();

		menus.addCategory("테스트 음료");
		long categoryId = menus.categories().stream()
			.filter(category -> category.name().equals("테스트 음료"))
			.findFirst().orElseThrow().id();
		menus.add("테스트 차", 1800, categoryId, List.of());
		long menuId = menus.groups().stream()
			.filter(group -> group.category().id() == categoryId)
			.flatMap(group -> group.menus().stream())
			.findFirst().orElseThrow().id();

		assertTrue(menus.forSession(summerSession).stream().anyMatch(menu -> menu.id() == menuId));
		assertTrue(menus.forSession(winterSession).stream().anyMatch(menu -> menu.id() == menuId));
		UUID orderId = UUID.randomUUID();
		assertEquals(1, orders.place(orderId, summerSession, Map.of(menuId, 1)));
		menus.update(menuId, "테스트 차 변경", 2200, categoryId);
		assertEquals("테스트 차", jdbc.queryForObject(
			"select name from sale_line where sale_id = ?", String.class, orderId.toString()));
		assertEquals(1800, jdbc.queryForObject(
			"select price from sale_line where sale_id = ?", Integer.class, orderId.toString()));

		assertTrue(menus.forSession(summerSession).stream().anyMatch(menu -> menu.id() == menuId));
		assertTrue(menus.forSession(winterSession).stream().anyMatch(menu -> menu.id() == menuId));
		camps.closeSession(summerSession);
		assertEquals(winterSession, camps.startSession(winterSession));
	}

	@Test
	void deletingCategoryAlsoRemovesItsMenusButPreservesPastOrder() {
		long campId = camps.createCamp(2026, CampService.Season.SUMMER);
		long sessionId = camps.startSession(camps.sessions(camps.rounds(campId).get(0).id()).get(0).id());
		menus.addCategory("삭제 테스트 카테고리");
		long categoryId = menus.categories().stream()
			.filter(category -> category.name().equals("삭제 테스트 카테고리"))
			.findFirst().orElseThrow().id();
		menus.add("삭제 테스트 메뉴", 1900, categoryId, List.of());
		long menuId = menus.groups().stream()
			.filter(group -> group.category().id() == categoryId)
			.flatMap(group -> group.menus().stream())
			.findFirst().orElseThrow().id();
		UUID orderId = UUID.randomUUID();
		orders.place(orderId, sessionId, Map.of(menuId, 1));
		em.flush();
		em.clear();

		menus.deleteCategory(categoryId);
		assertFalse(menus.categories().stream().anyMatch(category -> category.id() == categoryId));
		assertFalse(menus.forSession(sessionId).stream().anyMatch(menu -> menu.id() == menuId));
		assertFalse(menus.groups().stream()
			.flatMap(group -> group.menus().stream()).anyMatch(menu -> menu.id() == menuId));
		assertEquals("삭제 테스트 메뉴", jdbc.queryForObject(
			"select name from sale_line where sale_id = ? and menu_id = ?",
			String.class, orderId.toString(), menuId));
	}

	@Test
	void lastCategoryCanBeDeletedAndItsNameReused() {
		long defaultCategoryId = menus.categories().get(0).id();

		menus.deleteCategory(defaultCategoryId);
		menus.addCategory("기타");

		assertFalse(menus.categories().stream().anyMatch(category -> category.id() == defaultCategoryId));
		assertEquals(0, jdbc.queryForObject("select count(*) from menu where category_id = ? and deleted = false",
			Integer.class, defaultCategoryId));
		assertTrue(menus.categories().stream().anyMatch(category -> category.name().equals("기타")));
	}

	@Test
	void togglingGlobalSaleStateReturnsNewStateAndUpdatesAvailableMenus() {
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		long sessionId = camps.startSession(camps.sessions(camps.rounds(campId).get(0).id()).get(0).id());
		long menuId = menus.forSession(sessionId).get(0).id();

		assertFalse(menus.toggle(menuId));
		assertFalse(menus.forSession(sessionId).stream().anyMatch(menu -> menu.id() == menuId));
		assertTrue(menus.groupsForSession(sessionId).stream()
			.flatMap(group -> group.menus().stream())
			.anyMatch(menu -> menu.id() == menuId && !menu.active()));
		assertTrue(menus.toggle(menuId));
		assertTrue(menus.forSession(sessionId).stream().anyMatch(menu -> menu.id() == menuId));
	}

	@Test
	void swappingProductsAndSharedOptionsPersistsTheirNewPositions() {
		long campId = camps.createCamp(2026, CampService.Season.SUMMER);
		long firstCategory = menus.categories().get(0).id();
		menus.addCategory("순서 교환 카테고리");
		long secondCategory = menus.categories().stream()
			.filter(category -> category.name().equals("순서 교환 카테고리"))
			.findFirst().orElseThrow().id();
		menus.add("첫 번째 교환 상품", 1000, firstCategory, List.of());
		menus.add("두 번째 교환 상품", 2000, secondCategory, List.of());
		var products = menus.groups().stream()
			.flatMap(group -> group.menus().stream()).toList();
		long firstProduct = products.stream().filter(menu -> menu.name().equals("첫 번째 교환 상품"))
			.findFirst().orElseThrow().id();
		long secondProduct = products.stream().filter(menu -> menu.name().equals("두 번째 교환 상품"))
			.findFirst().orElseThrow().id();

		menus.swapMenus(firstProduct, secondProduct);

		var moved = menus.groups().stream()
			.flatMap(group -> group.menus().stream()).toList();
		assertEquals(secondCategory, moved.stream().filter(menu -> menu.id() == firstProduct)
			.findFirst().orElseThrow().categoryId());
		assertEquals(firstCategory, moved.stream().filter(menu -> menu.id() == secondProduct)
			.findFirst().orElseThrow().categoryId());

		menus.addSharedOption("첫 번째 교환 옵션", 100);
		menus.addSharedOption("두 번째 교환 옵션", 200);
		var options = menus.sharedOptions();
		long firstOption = options.stream().filter(option -> option.name().equals("첫 번째 교환 옵션"))
			.findFirst().orElseThrow().id();
		long secondOption = options.stream().filter(option -> option.name().equals("두 번째 교환 옵션"))
			.findFirst().orElseThrow().id();
		int firstPosition = options.stream().map(MenuService.Option::id).toList().indexOf(firstOption);
		int secondPosition = options.stream().map(MenuService.Option::id).toList().indexOf(secondOption);

		menus.swapSharedOptions(firstOption, secondOption);

		var reordered = menus.sharedOptions().stream().map(MenuService.Option::id).toList();
		assertEquals(secondOption, reordered.get(firstPosition));
		assertEquals(firstOption, reordered.get(secondPosition));
	}

	@Test
	void selectedMenuOptionsIncreaseTotalAndKeepOrderSnapshot() {
		long campId = camps.createCamp(2026, CampService.Season.SUMMER);
		long sessionId = camps.startSession(camps.sessions(camps.rounds(campId).get(0).id()).get(0).id());
		long menuId = menus.forSession(sessionId).get(0).id();
		int basePrice = menus.forSession(sessionId).get(0).price();
		menus.addOption(menuId, "곱빼기", 500);
		long optionId = menus.options(menuId).get(0).id();
		UUID orderId = UUID.randomUUID();

		orders.place(orderId, sessionId, Map.of(menuId, 2), Map.of(menuId, List.of(optionId)));
		em.flush();
		em.clear();
		assertEquals((long)(basePrice + 500) * 2,
			jdbc.queryForObject("select total from sale where id = ?", Long.class, orderId.toString()));
		assertEquals(basePrice + 500, jdbc.queryForObject(
			"select price from sale_line where sale_id = ? and menu_id = ?",
			Integer.class, orderId.toString(), menuId));

		menus.updateOption(menuId, optionId, "큰 사이즈", 900);
		assertEquals((long)(basePrice + 500) * 2,
			jdbc.queryForObject("select total from sale where id = ?", Long.class, orderId.toString()));
		assertTrue(jdbc.queryForObject(
			"select name from sale_line where sale_id = ? and menu_id = ?",
			String.class, orderId.toString(), menuId).contains("곱빼기"));
	}

	@Test
	void sharedOptionAppliesToDifferentMenusAndPreservesExistingOrder() {
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		long sessionId = camps.startSession(camps.sessions(camps.rounds(campId).get(0).id()).get(0).id());
		var available = menus.forSession(sessionId);
		var first = available.get(0);
		var second = available.get(1);
		menus.addSharedOption("공통 추가", 300);
		long optionId = menus.sharedOptions().stream()
			.filter(option -> option.name().equals("공통 추가"))
			.findFirst().orElseThrow().id();

		assertTrue(menus.options(first.id()).stream().anyMatch(option -> option.id() == optionId));
		assertTrue(menus.options(second.id()).stream().anyMatch(option -> option.id() == optionId));
		UUID orderId = UUID.randomUUID();
		orders.placeItems(orderId, sessionId, List.of(
			new OrderService.OrderItem(first.id(), 1, List.of(optionId)),
			new OrderService.OrderItem(second.id(), 1, List.of(optionId))));
		em.flush();
		em.clear();
		long originalTotal = first.price() + second.price() + 600L;
		assertEquals(originalTotal,
			jdbc.queryForObject("select total from sale where id = ?", Long.class, orderId.toString()));

		menus.updateSharedOption(optionId, "공통 추가 변경", 500);
		menus.deleteSharedOption(optionId);
		assertEquals(originalTotal,
			jdbc.queryForObject("select total from sale where id = ?", Long.class, orderId.toString()));
	}

	@Test
	void categoryAndMenuOrderCanBeChangedAndIsUsedForOrders() {
		long campId = camps.createCamp(2026, CampService.Season.SUMMER);
		long sessionId = camps.startSession(camps.sessions(camps.rounds(campId).get(0).id()).get(0).id());
		menus.addCategory("음료");
		menus.addCategory("간식");
		long drinks = menus.categories().stream()
			.filter(category -> category.name().equals("음료")).findFirst().orElseThrow().id();
		long snacks = menus.categories().stream()
			.filter(category -> category.name().equals("간식")).findFirst().orElseThrow().id();
		menus.add("차", 1500, drinks, List.of());
		menus.add("주스", 2000, drinks, List.of());
		List<MenuService.MenuItem> drinkMenus = menus.groups().stream()
			.filter(group -> group.category().id() == drinks).findFirst().orElseThrow().menus();
		long tea = drinkMenus.get(0).id();
		long juice = drinkMenus.get(1).id();

		List<Long> categoryOrder = menus.categories().stream().map(MenuService.Category::id).toList();
		categoryOrder = new java.util.ArrayList<>(categoryOrder);
		categoryOrder.remove(snacks);
		categoryOrder.add(categoryOrder.indexOf(drinks), snacks);
		menus.reorderCategories(categoryOrder);
		assertEquals(categoryOrder, menus.categories().stream().map(MenuService.Category::id).toList());
		menus.moveCategory(drinks, -1);
		assertTrue(menus.categories().stream().map(MenuService.Category::id).toList()
			.indexOf(drinks) < menus.categories().stream().map(MenuService.Category::id).toList()
			.indexOf(snacks));

		menus.reorderMenus(drinks, List.of(juice, tea));
		assertEquals(List.of(juice, tea), menus.groups().stream()
			.filter(group -> group.category().id() == drinks).findFirst().orElseThrow()
			.menus().stream().map(MenuService.MenuItem::id).toList());
		assertEquals(List.of(juice, tea), menus.forSession(sessionId).stream()
			.filter(menu -> menu.categoryId() == drinks).map(MenuService.MenuItem::id).toList());

		menus.update(juice, "주스", 2000, snacks);
		assertEquals(juice, menus.groups().stream()
			.filter(group -> group.category().id() == snacks).findFirst().orElseThrow()
			.menus().get(0).id());
		assertThrows(IllegalArgumentException.class, () -> menus.reorderMenus(drinks, List.of(juice)));
	}
}
