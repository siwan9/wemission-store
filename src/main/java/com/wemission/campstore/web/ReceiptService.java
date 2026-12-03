package com.wemission.campstore.web;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wemission.campstore.ordering.domain.PaymentMethod;
import com.wemission.campstore.ordering.domain.SaleStatus;

@Service
public class ReceiptService {
	private static final DateTimeFormatter PRINT_TIME = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
	private static final int PAGE_SIZE = 20;

	public record ReceiptItem(String name, int unitPrice, int quantity) {
		public long subtotal() {
			return Math.multiplyExact((long)unitPrice, quantity);
		}
	}

	public record Receipt(UUID id, int orderNumber, String createdAt, long total,
		String paymentMethod, String status, String accountInfo, List<ReceiptItem> items) {
	}

	public record ReceiptSummary(UUID id, int orderNumber, String createdAt,
		long total, String status, String paymentMethod, String memo, List<ReceiptItem> items) {
	}

	public record OrderPage(List<ReceiptSummary> orders, int page, int totalPages, long totalCount) {
	}

	private record Header(int orderNumber, String createdAt, long total,
		String paymentMethod, String status, String accountInfo) {
	}

	private final JdbcTemplate jdbc;

	public ReceiptService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Receipt receipt(long sessionId, UUID orderId) {
		Header header = jdbc.query("select order_number, created_at, total, payment_method, status, "
			+ "receipt_account_info "
			+ "from sale where session_id = ? and id = ?",
			(rs, row) -> new Header(rs.getInt("order_number"),
				formatTime(rs.getTimestamp("created_at")), rs.getLong("total"),
				PaymentMethod.valueOf(rs.getString("payment_method")).getLabel(),
				statusLabel(rs.getString("status")),
				rs.getString("receipt_account_info").isBlank() ? "계좌 정보 미설정"
					: rs.getString("receipt_account_info")),
			sessionId, orderId.toString()).stream().findFirst()
			.orElseThrow(() -> new IllegalArgumentException("영수증을 찾을 수 없습니다."));
		List<ReceiptItem> items = jdbc.query("select name, price, quantity from sale_line "
			+ "where sale_id = ? order by id",
			(rs, row) -> new ReceiptItem(rs.getString("name"),
				rs.getInt("price"), rs.getInt("quantity")), orderId.toString());
		return new Receipt(orderId, header.orderNumber(), header.createdAt(), header.total(),
			header.paymentMethod(), header.status(), header.accountInfo(), items);
	}

	public List<ReceiptSummary> summaries(long sessionId) {
		return loadSummaries(sessionId, false, null, null);
	}

	@Transactional(readOnly = true)
	public OrderPage page(long sessionId, int requestedPage, boolean memosOnly) {
		String filter = memosOnly ? " and btrim(memo) <> ''" : "";
		Long count = jdbc.queryForObject("select count(*) from sale where session_id = ?" + filter,
			Long.class, sessionId);
		long totalCount = count == null ? 0 : count;
		int totalPages = Math.max(1, Math.toIntExact((totalCount + PAGE_SIZE - 1) / PAGE_SIZE));
		int page = Math.max(1, Math.min(requestedPage, totalPages));
		return new OrderPage(loadSummaries(sessionId, memosOnly, PAGE_SIZE, (page - 1) * PAGE_SIZE),
			page, totalPages, totalCount);
	}

	private List<ReceiptSummary> loadSummaries(long sessionId, boolean memosOnly, Integer limit, Integer offset) {
		String filter = memosOnly ? " and btrim(memo) <> ''" : "";
		String sql = "select id, order_number, created_at, total, status, payment_method, memo "
			+ "from sale where session_id = ?" + filter + " order by order_number desc";
		List<ReceiptSummary> rows = limit == null
			? jdbc.query(sql, (rs, row) -> mapSummary(rs), sessionId)
			: jdbc.query(sql + " limit ? offset ?", (rs, row) -> mapSummary(rs), sessionId, limit, offset);
		if (rows.isEmpty())
			return rows;
		String placeholders = String.join(",", Collections.nCopies(rows.size(), "?"));
		Object[] ids = rows.stream().map(row -> row.id().toString()).toArray();
		Map<String, List<ReceiptItem>> itemsBySale = new HashMap<>();
		jdbc.query("select l.sale_id, l.name, l.price, l.quantity from sale_line l "
			+ "where l.sale_id in (" + placeholders + ") order by l.id",
			rs -> {
				itemsBySale.computeIfAbsent(rs.getString("sale_id"), ignored -> new ArrayList<>())
					.add(new ReceiptItem(rs.getString("name"), rs.getInt("price"), rs.getInt("quantity")));
			}, ids);
		return rows.stream().map(row -> new ReceiptSummary(row.id(), row.orderNumber(), row.createdAt(),
			row.total(), row.status(), row.paymentMethod(), row.memo(),
			itemsBySale.getOrDefault(row.id().toString(), List.of()))).toList();
	}

	private ReceiptSummary mapSummary(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new ReceiptSummary(UUID.fromString(rs.getString("id")),
			rs.getInt("order_number"), formatTime(rs.getTimestamp("created_at")),
			rs.getLong("total"), statusLabel(rs.getString("status")),
			PaymentMethod.valueOf(rs.getString("payment_method")).getLabel(), rs.getString("memo"), List.of());
	}

	private String formatTime(java.sql.Timestamp timestamp) {
		return timestamp.toInstant().atZone(ZoneId.of("Asia/Seoul")).format(PRINT_TIME);
	}

	private String statusLabel(String status) {
		return switch (SaleStatus.valueOf(status)) {
			case COOKING -> "조리 중";
			case COMPLETED -> "조리 완료";
			case PICKED_UP -> "수령 완료";
			case CANCELLED -> "취소";
		};
	}
}
