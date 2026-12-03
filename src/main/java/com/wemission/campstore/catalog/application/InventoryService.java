package com.wemission.campstore.catalog.application;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {
	public record StockItem(long menuId, String menuName, long categoryId,
		String categoryName, int price, boolean active, boolean managed, int quantity) {
	}

	public record StockCategory(long id, String name) {
	}

	private record Stock(String name, boolean managed, int quantity) {
	}

	private final JdbcTemplate jdbc;

	public InventoryService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<StockItem> items() {
		return jdbc.query("select m.id, m.name, m.price, m.active, c.id as category_id, "
			+ "c.name as category_name, m.stock_managed, m.stock_quantity from menu m "
			+ "join menu_category c on c.id = m.category_id "
			+ "where m.deleted = false and c.deleted = false "
			+ "order by c.sort_order, c.id, m.sort_order, m.id",
			(rs, row) -> new StockItem(rs.getLong("id"), rs.getString("name"),
				rs.getLong("category_id"), rs.getString("category_name"),
				rs.getInt("price"), rs.getBoolean("active"),
				rs.getBoolean("stock_managed"), rs.getInt("stock_quantity")));
	}

	@Transactional
	public void setManaged(long menuId, boolean managed) {
		if (jdbc.update("update menu set stock_managed = ? where id = ? and deleted = false",
			managed, menuId) == 0)
			throw new IllegalArgumentException("메뉴를 찾을 수 없습니다.");
	}

	@Transactional
	public void setQuantity(long menuId, int quantity, int expectedQuantity) {
		if (quantity < 0 || quantity > 1_000_000)
			throw new IllegalArgumentException("재고 수량은 0~1,000,000개여야 합니다.");
		Stock stock = lockStock(menuId);
		if (stock.quantity() != expectedQuantity)
			throw new IllegalArgumentException("주문으로 재고가 변경되었습니다. 새 수량을 확인한 뒤 다시 저장해주세요.");
		jdbc.update("update menu set stock_quantity = ? where id = ?", quantity, menuId);
	}

	@Transactional
	public void setSoldOut(long menuId, boolean soldOut) {
		if (jdbc.update("update menu set active = ? where id = ? and deleted = false",
			!soldOut, menuId) == 0)
			throw new IllegalArgumentException("메뉴를 찾을 수 없습니다.");
	}

	@Transactional
	public void adjust(long menuId, int change) {
		if (change == 0 || change < -1_000_000 || change > 1_000_000)
			throw new IllegalArgumentException("재고 변경 수량을 확인해주세요.");
		Stock stock = lockStock(menuId);
		long updated = (long)stock.quantity() + change;
		if (updated < 0 || updated > Integer.MAX_VALUE)
			throw new IllegalArgumentException("재고 수량은 0개 이상이어야 합니다.");
		jdbc.update("update menu set stock_quantity = ? where id = ?", updated, menuId);
	}

	@Transactional
	public void syncReservation(UUID saleId, Map<Long, Integer> orderedQuantities) {
		syncReservation(saleId, orderedQuantities, false);
	}

	@Transactional
	public void syncReservation(UUID saleId, Map<Long, Integer> orderedQuantities,
		boolean allowInsufficientStock) {
		String id = saleId.toString();
		var reserved = new TreeMap<Long, Integer>();
		jdbc.query("select menu_id, quantity from sale_inventory where sale_id = ?",
			(rs, row) -> reserved.put(rs.getLong("menu_id"), rs.getInt("quantity")), id);
		var menuIds = new TreeMap<Long, Integer>();
		menuIds.putAll(reserved);
		menuIds.putAll(orderedQuantities);
		for (long menuId : menuIds.keySet()) {
			Stock stock = lockStock(menuId);
			int previous = reserved.getOrDefault(menuId, 0);
			int ordered = stock.managed() ? orderedQuantities.getOrDefault(menuId, 0) : 0;
			if (ordered < 0)
				throw new IllegalArgumentException("주문 수량을 확인해주세요.");
			if (ordered == 0 && previous == 0)
				continue;
			long available = (long)stock.quantity() + previous;
			if (ordered > available && !allowInsufficientStock)
				throw new IllegalArgumentException(stock.name() + " 재고가 부족합니다. 남은 수량: "
					+ stock.quantity() + "개");
			int requested = (int)Math.min(ordered, available);
			int difference = requested - previous;
			long remaining = (long)stock.quantity() - difference;
			if (remaining > Integer.MAX_VALUE)
				throw new IllegalArgumentException(stock.name() + " 재고 수량이 너무 큽니다.");
			if (difference != 0)
				jdbc.update("update menu set stock_quantity = stock_quantity - ? where id = ?",
					difference, menuId);
			if (requested == 0)
				jdbc.update("delete from sale_inventory where sale_id = ? and menu_id = ?", id, menuId);
			else
				jdbc.update("insert into sale_inventory (sale_id, menu_id, quantity) values (?, ?, ?) "
					+ "on conflict (sale_id, menu_id) do update set quantity = excluded.quantity",
					id, menuId, requested);
		}
	}

	@Transactional
	public void releaseReservation(UUID saleId) {
		syncReservation(saleId, Map.of());
	}

	private Stock lockStock(long menuId) {
		return jdbc.query("select name, stock_managed, stock_quantity from menu "
			+ "where id = ? for update",
			(rs, row) -> new Stock(rs.getString("name"), rs.getBoolean("stock_managed"),
				rs.getInt("stock_quantity")), menuId).stream().findFirst()
			.orElseThrow(() -> new IllegalArgumentException("메뉴를 찾을 수 없습니다."));
	}
}
