package com.wemission.campstore.ordering.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Service
@Transactional(readOnly = true)
public class StoreQueryService {
	private static final DateTimeFormatter HOUR_KEY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
	private static final DateTimeFormatter HOUR_LABEL = DateTimeFormatter.ofPattern("HH시");
	private static final DateTimeFormatter HOUR_TITLE = DateTimeFormatter.ofPattern("MM.dd HH:00");

	@PersistenceContext
	private EntityManager em;

	public record MenuSales(String name, long quantity, BigDecimal amount) {
	}

	public record SalesSession(long id, String campName, String roundName, int dayNumber, LocalDate date) {
		public String label() {
			return campName + " · " + roundName + " · " + dayNumber + "일차 (" + date + ")";
		}
	}

	public record SalesLine(int orderNumber, String createdAt, String paymentMethod,
		String menuName, int unitPrice, int quantity) {
		public long amount() {
			return (long)unitPrice * quantity;
		}
	}

	public record HourlySales(String label, String title, long count, BigDecimal amount,
		int countHeight, int amountHeight) {
	}

	private record HourTotal(long count, BigDecimal amount) {
	}

	public record Dashboard(BigDecimal total, long count, long quantity,
		BigDecimal accountTransfer, BigDecimal cash, BigDecimal unspecified,
		List<MenuSales> rows, List<HourlySales> hours) {
	}

	public record SalesExport(Dashboard dashboard, List<SalesLine> lines) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public SalesExport salesExport(long sessionId) {
		return new SalesExport(dashboard(sessionId), salesLines(sessionId));
	}

	public List<SalesSession> salesSessions() {
		@SuppressWarnings("unchecked")
		List<Object[]> records = em.createNativeQuery(
			"select bs.id, c.name, r.name, bs.day_number, bs.business_date "
				+ "from sale s join business_session bs on bs.id = s.session_id "
				+ "join camp_round r on r.id = bs.round_id join camp c on c.id = r.camp_id "
				+ "where s.status = 'PICKED_UP' "
				+ "group by bs.id, c.name, r.name, bs.day_number, bs.business_date "
				+ "order by bs.business_date desc, bs.id desc")
			.getResultList();
		return records.stream()
			.map(row -> new SalesSession(((Number)row[0]).longValue(), (String)row[1], (String)row[2],
				((Number)row[3]).intValue(), LocalDate.parse(row[4].toString())))
			.toList();
	}

	public List<SalesSession> orderSessions() {
		@SuppressWarnings("unchecked")
		List<Object[]> records = em.createNativeQuery(
			"select bs.id, c.name, r.name, bs.day_number, bs.business_date "
				+ "from business_session bs "
				+ "join camp_round r on r.id = bs.round_id join camp c on c.id = r.camp_id "
				+ "where bs.business_date is not null "
				+ "order by bs.business_date desc, bs.id desc")
			.getResultList();
		return records.stream()
			.map(row -> new SalesSession(((Number)row[0]).longValue(), (String)row[1], (String)row[2],
				((Number)row[3]).intValue(), LocalDate.parse(row[4].toString())))
			.toList();
	}

	public List<SalesLine> salesLines(long sessionId) {
		@SuppressWarnings("unchecked")
		List<Object[]> records = em.createNativeQuery(
			"select s.order_number, to_char(s.created_at at time zone 'Asia/Seoul', 'YYYY-MM-DD HH24:MI:SS'), "
				+ "s.payment_method, l.name, l.price, l.quantity "
				+ "from sale s join sale_line l on l.sale_id = s.id "
				+ "where s.session_id = :sessionId and s.status = 'PICKED_UP' "
				+ "order by s.order_number, l.id")
			.setParameter("sessionId", sessionId)
			.getResultList();
		return records.stream()
			.map(row -> new SalesLine(((Number)row[0]).intValue(), (String)row[1], (String)row[2],
				(String)row[3], ((Number)row[4]).intValue(), ((Number)row[5]).intValue()))
			.toList();
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Dashboard dashboard(long sessionId) {
		Object[] summary = (Object[])em.createNativeQuery(
				"select coalesce(sum(cast(total as numeric)), 0), count(*), "
					+ "coalesce(sum(cast(total as numeric)) filter (where payment_method = 'ACCOUNT_TRANSFER'), 0), "
					+ "coalesce(sum(cast(total as numeric)) filter (where payment_method = 'CASH'), 0), "
					+ "coalesce(sum(cast(total as numeric)) filter (where payment_method = 'UNSPECIFIED'), 0) "
					+ "from sale where session_id = :sessionId and status = 'PICKED_UP'")
			.setParameter("sessionId", sessionId)
			.getSingleResult();
		@SuppressWarnings("unchecked")
		List<Object[]> records = em.createNativeQuery(
				"select l.name,sum(l.quantity),sum(cast(l.price as numeric)*l.quantity) from sale_line l join sale s on s.id=l.sale_id where s.session_id=:sessionId and s.status = 'PICKED_UP' group by l.name order by sum(l.quantity) desc,l.name")
			.setParameter("sessionId", sessionId)
			.getResultList();
		var rows = records.stream()
			.map(r -> new MenuSales((String)r[0], ((Number)r[1]).longValue(), new BigDecimal(r[2].toString())))
			.toList();
		BigDecimal total = new BigDecimal(summary[0].toString());
		long count = ((Number)summary[1]).longValue();
		long quantity = rows.stream().mapToLong(MenuSales::quantity).sum();
		return new Dashboard(total, count, quantity,
			new BigDecimal(summary[2].toString()), new BigDecimal(summary[3].toString()),
			new BigDecimal(summary[4].toString()), rows, hourlySales(sessionId));
	}

	private List<HourlySales> hourlySales(long sessionId) {
		@SuppressWarnings("unchecked")
		List<Object[]> records = em.createNativeQuery(
				"select to_char(date_trunc('hour', created_at at time zone 'Asia/Seoul'), 'YYYY-MM-DD HH24:MI'), "
					+ "count(*), coalesce(sum(cast(total as numeric)), 0) "
					+ "from sale where session_id = :sessionId and status = 'PICKED_UP' "
					+ "group by 1 order by 1")
			.setParameter("sessionId", sessionId)
			.getResultList();
		if (records.isEmpty())
			return List.of();

		Map<LocalDateTime, HourTotal> totals = new HashMap<>();
		for (Object[] row : records)
			totals.put(LocalDateTime.parse((String)row[0], HOUR_KEY),
				new HourTotal(((Number)row[1]).longValue(), new BigDecimal(row[2].toString())));
		LocalDateTime first = LocalDateTime.parse((String)records.get(0)[0], HOUR_KEY);
		LocalDateTime last = LocalDateTime.parse((String)records.get(records.size() - 1)[0], HOUR_KEY);
		long maxCount = totals.values().stream().mapToLong(HourTotal::count).max().orElse(0);
		BigDecimal maxAmount = totals.values().stream().map(HourTotal::amount)
			.max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
		var hours = new ArrayList<HourlySales>();
		for (LocalDateTime hour = first; !hour.isAfter(last); hour = hour.plusHours(1)) {
			HourTotal value = totals.getOrDefault(hour, new HourTotal(0, BigDecimal.ZERO));
			int countHeight = maxCount == 0 ? 0
				: (int)Math.max(value.count() == 0 ? 0 : 5, Math.round(value.count() * 100.0 / maxCount));
			int amountHeight = maxAmount.signum() == 0 ? 0
				: value.amount().multiply(BigDecimal.valueOf(100))
					.divide(maxAmount, 0, RoundingMode.HALF_UP).intValue();
			if (value.amount().signum() > 0)
				amountHeight = Math.max(5, amountHeight);
			hours.add(new HourlySales(hour.format(HOUR_LABEL), hour.format(HOUR_TITLE),
				value.count(), value.amount(), countHeight, amountHeight));
		}
		return hours;
	}
}
