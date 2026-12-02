package com.wemission.campstore.catalog.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MenuService {
	private final JdbcTemplate jdbc;

	public MenuService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public record Category(long id, String name) {
	}

	public record MenuItem(long id, String name, int price, boolean active,
						   long categoryId, boolean selected) {
	}

	public record MenuGroup(Category category, List<MenuItem> menus) {
	}

	public record Option(long id, long menuId, String name, int additionalPrice) {
	}

	public record OptionDraft(String name, int additionalPrice) {
	}

	private record MenuPosition(long id, long categoryId, long sortOrder) {
	}

	private record OptionPosition(long id, long sortOrder) {
	}

	public List<Option> sharedOptions() {
		return jdbc.query("select id, name, additional_price from menu_option "
				+ "where menu_id is null order by sort_order, id",
			(rs, row) -> new Option(rs.getLong("id"), 0,
				rs.getString("name"), rs.getInt("additional_price")));
	}

	public List<Option> options(long menuId) {
		return jdbc.query("select id, menu_id, name, additional_price from menu_option "
				+ "where menu_id = ? or menu_id is null order by sort_order, id",
			(rs, row) -> new Option(rs.getLong("id"), rs.getLong("menu_id"),
				rs.getString("name"), rs.getInt("additional_price")), menuId);
	}

	public void addSharedOption(String name, int additionalPrice) {
		try {
			jdbc.update("insert into menu_option (menu_id, name, additional_price, sort_order) "
					+ "values (null, ?, ?, "
					+ "(select coalesce(max(sort_order), 0) + 1 from menu_option where menu_id is null))",
				validOptionName(name), validPrice(additionalPrice));
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 이름과 금액의 공통 옵션이 이미 있습니다.", ex);
		}
	}

	public void updateSharedOption(long optionId, String name, int additionalPrice) {
		try {
			if (jdbc.update("update menu_option set name = ?, additional_price = ? "
					+ "where id = ? and menu_id is null",
				validOptionName(name), validPrice(additionalPrice), optionId) == 0)
				throw new IllegalArgumentException("공통 옵션을 찾을 수 없습니다.");
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 이름과 금액의 공통 옵션이 이미 있습니다.", ex);
		}
	}

	public void deleteSharedOption(long optionId) {
		if (jdbc.update("delete from menu_option where id = ? and menu_id is null", optionId) == 0)
			throw new IllegalArgumentException("공통 옵션을 찾을 수 없습니다.");
	}

	@Transactional
	public void swapSharedOptions(long firstId, long secondId) {
		if (firstId == secondId)
			throw new IllegalArgumentException("서로 다른 옵션을 선택해주세요.");
		List<OptionPosition> positions = jdbc.query("select id, sort_order from menu_option "
				+ "where id in (?, ?) and menu_id is null for update",
			(rs, row) -> new OptionPosition(rs.getLong("id"), rs.getLong("sort_order")),
			firstId, secondId);
		if (positions.size() != 2)
			throw new IllegalArgumentException("순서를 바꿀 옵션을 찾을 수 없습니다.");
		OptionPosition first = positions.stream().filter(option -> option.id() == firstId).findFirst().orElseThrow();
		OptionPosition second = positions.stream().filter(option -> option.id() == secondId).findFirst().orElseThrow();
		jdbc.update("update menu_option set sort_order = ? where id = ?", second.sortOrder(), firstId);
		jdbc.update("update menu_option set sort_order = ? where id = ?", first.sortOrder(), secondId);
	}

	public List<Category> categories() {
		return jdbc.query("select id, name from menu_category where deleted = false order by sort_order, id",
			(rs, row) -> new Category(rs.getLong("id"), rs.getString("name")));
	}

	public List<MenuGroup> groupsForCamp(long campId) {
		List<MenuItem> items = jdbc.query("select m.id, m.name, m.price, m.active, m.category_id, "
				+ "(cm.menu_id is not null) as selected from menu m "
				+ "left join camp_menu cm on cm.menu_id = m.id and cm.camp_id = ? "
				+ "where m.deleted = false order by m.category_id, m.sort_order, m.id",
			this::mapMenu, campId);
		return group(items, false);
	}

	public List<MenuGroup> groupsForSession(long sessionId) {
		return group(querySessionMenus(sessionId, false), true);
	}

	public List<MenuGroup> groupsForSessionIncludingEmpty(long sessionId) {
		return group(querySessionMenus(sessionId, false), false);
	}

	public List<MenuItem> forSession(long sessionId) {
		return querySessionMenus(sessionId, true);
	}

	private List<MenuItem> querySessionMenus(long sessionId, boolean onlyActive) {
		return jdbc.query("select m.id, m.name, m.price, m.active, m.category_id, "
				+ "true as selected from menu m "
				+ "join camp_menu cm on cm.menu_id = m.id "
				+ "join camp_round r on r.camp_id = cm.camp_id "
				+ "join business_session bs on bs.round_id = r.id "
				+ "where bs.id = ? and m.deleted = false "
				+ (onlyActive ? "and m.active = true " : "")
				+ "order by m.category_id, m.sort_order, m.id",
			this::mapMenu, sessionId);
	}

	public void addCategory(String name) {
		try {
			jdbc.update("insert into menu_category (name, sort_order) values (?, "
					+ "(select coalesce(max(sort_order), 0) + 1 from menu_category))",
				validCategoryName(name));
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 이름의 카테고리가 이미 있습니다.", ex);
		}
	}

	public void renameCategory(long categoryId, String name) {
		try {
			if (jdbc.update("update menu_category set name = ? where id = ? and deleted = false",
				validCategoryName(name), categoryId) == 0)
				throw new IllegalArgumentException("카테고리를 찾을 수 없습니다.");
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 이름의 카테고리가 이미 있습니다.", ex);
		}
	}

	@Transactional
	public void reorderCategories(List<Long> ids) {
		List<Long> existing = jdbc.query("select id from menu_category "
				+ "where deleted = false order by sort_order, id for update",
			(rs, row) -> rs.getLong("id"));
		reorder("menu_category", existing, ids);
	}

	@Transactional
	public void deleteCategory(long categoryId) {
		if (jdbc.update("update menu_category set deleted = true "
			+ "where id = ? and deleted = false", categoryId) == 0)
			throw new IllegalArgumentException("카테고리를 찾을 수 없습니다.");
		jdbc.update("update menu set deleted = true, active = false "
			+ "where category_id = ? and deleted = false", categoryId);
		jdbc.update("delete from camp_menu where menu_id in "
			+ "(select id from menu where category_id = ?)", categoryId);
	}

	@Transactional
	public void add(String name, int price, long categoryId, long campId) {
		add(name, price, categoryId, campId, List.of());
	}

	@Transactional
	public void add(String name, int price, long categoryId, long campId, List<OptionDraft> options) {
		checkCategory(categoryId);
		checkCamp(campId);
		if (options.size() > 10)
			throw new IllegalArgumentException("메뉴 옵션은 최대 10개까지 만들 수 있습니다.");
		long menuId = jdbc.queryForObject(
			"insert into menu (name, price, category_id, sort_order) values (?, ?, ?, "
				+ "(select coalesce(max(sort_order), 0) + 1 from menu where category_id = ?)) returning id",
			Long.class, validName(name), validPrice(price), categoryId, categoryId);
		jdbc.update("insert into camp_menu (camp_id, menu_id) values (?, ?)", campId, menuId);
		for (OptionDraft option : options)
			addOption(menuId, option.name(), option.additionalPrice());
	}

	public void addOption(long menuId, String name, int additionalPrice) {
		checkMenu(menuId);
		if (options(menuId).size() >= 10)
			throw new IllegalArgumentException("메뉴 옵션은 최대 10개까지 만들 수 있습니다.");
		try {
			jdbc.update("insert into menu_option (menu_id, name, additional_price, sort_order) "
					+ "values (?, ?, ?, "
					+ "(select coalesce(max(sort_order), 0) + 1 from menu_option where menu_id = ?))",
				menuId, validOptionName(name), validPrice(additionalPrice), menuId);
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 이름의 옵션이 이미 있습니다.", ex);
		}
	}

	public void updateOption(long menuId, long optionId, String name, int additionalPrice) {
		try {
			if (jdbc.update("update menu_option set name = ?, additional_price = ? "
					+ "where id = ? and menu_id = ?",
				validOptionName(name), validPrice(additionalPrice), optionId, menuId) == 0)
				throw new IllegalArgumentException("옵션을 찾을 수 없습니다.");
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 이름의 옵션이 이미 있습니다.", ex);
		}
	}

	public void deleteOption(long menuId, long optionId) {
		if (jdbc.update("delete from menu_option where id = ? and menu_id = ?", optionId, menuId) == 0)
			throw new IllegalArgumentException("옵션을 찾을 수 없습니다.");
	}

	@Transactional
	public void update(long id, String name, int price, long categoryId) {
		checkCategory(categoryId);
		Long previousCategoryId = jdbc.query(
				"select category_id from menu where id = ? and deleted = false",
				(rs, row) -> rs.getLong("category_id"), id).stream().findFirst()
			.orElseThrow(() -> new IllegalArgumentException("메뉴를 찾을 수 없습니다."));
		long sortOrder = previousCategoryId == categoryId
			? jdbc.queryForObject("select sort_order from menu where id = ?", Long.class, id)
			: jdbc.queryForObject("select coalesce(max(sort_order), 0) + 1 from menu "
			+ "where category_id = ?", Long.class, categoryId);
		if (jdbc.update("update menu set name = ?, price = ?, category_id = ?, sort_order = ? "
				+ "where id = ? and deleted = false",
			validName(name), validPrice(price), categoryId, sortOrder, id) == 0)
			throw new IllegalArgumentException("메뉴를 찾을 수 없습니다.");
	}

	@Transactional
	public void reorderMenus(long categoryId, List<Long> ids) {
		checkCategory(categoryId);
		List<Long> existing = jdbc.query("select id from menu "
				+ "where category_id = ? and deleted = false order by sort_order, id for update",
			(rs, row) -> rs.getLong("id"), categoryId);
		reorder("menu", existing, ids);
	}

	@Transactional
	public void swapMenus(long firstId, long secondId) {
		if (firstId == secondId)
			throw new IllegalArgumentException("서로 다른 상품을 선택해주세요.");
		List<MenuPosition> positions = jdbc.query("select id, category_id, sort_order from menu "
				+ "where id in (?, ?) and deleted = false for update",
			(rs, row) -> new MenuPosition(rs.getLong("id"), rs.getLong("category_id"),
				rs.getLong("sort_order")), firstId, secondId);
		if (positions.size() != 2)
			throw new IllegalArgumentException("순서를 바꿀 상품을 찾을 수 없습니다.");
		MenuPosition first = positions.stream().filter(menu -> menu.id() == firstId).findFirst().orElseThrow();
		MenuPosition second = positions.stream().filter(menu -> menu.id() == secondId).findFirst().orElseThrow();
		jdbc.update("update menu set category_id = ?, sort_order = ? where id = ?",
			second.categoryId(), second.sortOrder(), firstId);
		jdbc.update("update menu set category_id = ?, sort_order = ? where id = ?",
			first.categoryId(), first.sortOrder(), secondId);
	}

	public boolean toggle(long id) {
		return jdbc.query("update menu set active = not active "
					+ "where id = ? and deleted = false returning active",
				(rs, row) -> rs.getBoolean("active"), id)
			.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("메뉴를 찾을 수 없습니다."));
	}

	@Transactional
	public void delete(long id) {
		if (jdbc.update("update menu set deleted = true, active = false "
			+ "where id = ? and deleted = false", id) == 0)
			throw new IllegalArgumentException("메뉴를 찾을 수 없습니다.");
		jdbc.update("delete from camp_menu where menu_id = ?", id);
	}

	@Transactional
	public void setCampMenu(long campId, long menuId, boolean selected) {
		checkCamp(campId);
		if (jdbc.queryForObject("select count(*) from menu where id = ? and deleted = false",
			Integer.class, menuId) == 0)
			throw new IllegalArgumentException("메뉴를 찾을 수 없습니다.");
		if (selected)
			jdbc.update("insert into camp_menu (camp_id, menu_id) values (?, ?) "
				+ "on conflict (camp_id, menu_id) do nothing", campId, menuId);
		else
			jdbc.update("delete from camp_menu where camp_id = ? and menu_id = ?", campId, menuId);
	}

	private List<MenuGroup> group(List<MenuItem> items, boolean omitEmpty) {
		Map<Long, List<MenuItem>> byCategory = new HashMap<>();
		for (MenuItem item : items)
			byCategory.computeIfAbsent(item.categoryId(), ignored -> new ArrayList<>()).add(item);
		return categories().stream()
			.map(category -> new MenuGroup(category,
				byCategory.getOrDefault(category.id(), List.of())))
			.filter(group -> !omitEmpty || !group.menus().isEmpty())
			.toList();
	}

	private void reorder(String table, List<Long> existing, List<Long> ids) {
		if (ids == null || ids.size() != existing.size()
			|| !new HashSet<>(ids).equals(new HashSet<>(existing)))
			throw new IllegalArgumentException("목록이 변경되었습니다. 화면을 새로고침한 뒤 다시 시도해주세요.");
		for (int i = 0; i < ids.size(); i++)
			jdbc.update("update " + table + " set sort_order = ? where id = ?",
				i + 1L, ids.get(i));
	}

	private MenuItem mapMenu(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		return new MenuItem(rs.getLong("id"), rs.getString("name"), rs.getInt("price"),
			rs.getBoolean("active"), rs.getLong("category_id"), rs.getBoolean("selected"));
	}

	private void checkCategory(long categoryId) {
		if (jdbc.queryForObject("select count(*) from menu_category where id = ? and deleted = false",
			Integer.class, categoryId) == 0)
			throw new IllegalArgumentException("카테고리를 찾을 수 없습니다.");
	}

	private void checkMenu(long menuId) {
		if (jdbc.queryForObject("select count(*) from menu where id = ? and deleted = false",
			Integer.class, menuId) == 0)
			throw new IllegalArgumentException("메뉴를 찾을 수 없습니다.");
	}

	private String validOptionName(String name) {
		if (name == null || name.isBlank() || name.trim().length() > 50)
			throw new IllegalArgumentException("옵션 이름은 1~50자로 입력해주세요.");
		return name.trim();
	}

	private void checkCamp(long campId) {
		if (jdbc.queryForObject("select count(*) from camp where id = ?", Integer.class, campId) == 0)
			throw new IllegalArgumentException("캠프를 찾을 수 없습니다.");
	}

	private String validCategoryName(String name) {
		if (name == null || name.isBlank() || name.trim().length() > 60)
			throw new IllegalArgumentException("카테고리 이름은 1~60자로 입력해주세요.");
		return name.trim();
	}

	private String validName(String name) {
		if (name == null || name.isBlank() || name.trim().length() > 80)
			throw new IllegalArgumentException("메뉴 이름은 1~80자로 입력해주세요.");
		return name.trim();
	}

	private int validPrice(int price) {
		if (price < 0)
			throw new IllegalArgumentException("가격은 0원 이상이어야 합니다.");
		return price;
	}
}
