package com.wemission.campstore.ordering.application;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CampService {
	private static final Pattern ROUND_NAME = Pattern.compile("^(\\d+)차 캠프$");

	private final JdbcTemplate jdbc;

	public CampService(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public enum Season {
		SPRING("봄"), SUMMER("여름"), AUTUMN("가을"), WINTER("겨울");

		private final String label;

		Season(String label) {
			this.label = label;
		}

		public String getLabel() {
			return label;
		}
	}

	public record Camp(long id, String name, Integer year, Season season) {
	}

	public record ReceiptAccount(String bank, String accountNumber, String holder) {
		public boolean complete() {
			return !bank.isBlank() && !accountNumber.isBlank() && !holder.isBlank();
		}
	}

	public record Round(long id, long campId, String name) {
		public Integer number() {
			Matcher matcher = ROUND_NAME.matcher(name);
			if (!matcher.matches())
				return null;
			try {
				return Integer.valueOf(matcher.group(1));
			} catch (NumberFormatException ex) {
				return null;
			}
		}
	}

	public record Session(long id, long roundId, int dayNumber, LocalDate date, boolean closed) {
		public boolean started() {
			return date != null;
		}

		public static Session createEmpty() {
			return new Session(-1, -1, -1, LocalDate.now(), true);
		}
	}

	public record RoundOverview(Round round, List<Session> days) {
		public boolean active() {
			return days.stream().anyMatch(day -> day.started() && !day.closed());
		}
	}

	public record CampOverview(Camp camp, List<RoundOverview> rounds) {
		public boolean active() {
			return rounds.stream().anyMatch(RoundOverview::active);
		}
	}

	public record YearGroup(Integer year, List<CampOverview> camps) {
	}

	public List<YearGroup> groupedOverview() {
		Map<Integer, List<CampOverview>> groups = new LinkedHashMap<>();
		for (CampOverview view : overview())
			groups.computeIfAbsent(view.camp().year(), ignored -> new ArrayList<>()).add(view);
		return groups.entrySet().stream()
			.map(entry -> new YearGroup(entry.getKey(), entry.getValue()))
			.toList();
	}

	public List<CampOverview> overview() {
		return camps().stream().map(camp -> new CampOverview(camp,
				rounds(camp.id()).stream().map(round -> new RoundOverview(round, sessions(round.id())))
					.toList()))
			.toList();
	}

	public List<Camp> camps() {
		return jdbc.query("select id, name, camp_year, season from camp "
				+ "order by camp_year desc nulls last, "
				+ "case season when 'SPRING' then 1 when 'SUMMER' then 2 "
				+ "when 'AUTUMN' then 3 when 'WINTER' then 4 else 5 end, id desc",
			(rs, row) -> mapCamp(rs));
	}

	public Camp camp(long id) {
		return jdbc.query("select id, name, camp_year, season from camp where id = ?",
				(rs, row) -> mapCamp(rs), id)
			.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("캠프를 찾을 수 없습니다."));
	}

	public ReceiptAccount receiptAccount() {
		return jdbc.queryForObject("select bank, account_number, holder "
				+ "from store_receipt_account where id = 1",
			(rs, row) -> new ReceiptAccount(rs.getString("bank"),
				rs.getString("account_number"), rs.getString("holder")));
	}

	public void updateReceiptAccount(String bank, String accountNumber, String holder) {
		bank = validAccountPart(bank, 60);
		accountNumber = validAccountPart(accountNumber, 80);
		holder = validAccountPart(holder, 60);
		if ((!bank.isEmpty() || !accountNumber.isEmpty() || !holder.isEmpty())
			&& (bank.isEmpty() || accountNumber.isEmpty() || holder.isEmpty()))
			throw new IllegalArgumentException("은행·계좌번호·예금주를 모두 입력해주세요.");
		if (jdbc.update("update store_receipt_account set bank = ?, account_number = ?, holder = ? "
			+ "where id = 1", bank, accountNumber, holder) != 1)
			throw new IllegalStateException("기본 영수증 계좌 정보를 찾을 수 없습니다.");
	}

	public String receiptAccountInfo() {
		ReceiptAccount account = receiptAccount();
		if (!account.complete())
			return "";
		return account.bank() + " " + account.accountNumber()
			+ " · " + account.holder();
	}

	private String validAccountPart(String value, int limit) {
		String text = value == null ? "" : value.trim();
		if (text.length() > limit)
			throw new IllegalArgumentException("계좌 정보가 너무 깁니다.");
		return text;
	}

	public List<Round> rounds(long campId) {
		return jdbc.query("select id, camp_id, name from camp_round where camp_id = ? order by id",
			(rs, row) -> new Round(rs.getLong("id"), rs.getLong("camp_id"), rs.getString("name")), campId);
	}

	public Round round(long id) {
		return jdbc.query("select id, camp_id, name from camp_round where id = ?",
				(rs, row) -> new Round(rs.getLong("id"), rs.getLong("camp_id"), rs.getString("name")), id)
			.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("차수 캠프를 찾을 수 없습니다."));
	}

	public List<Session> sessions(long roundId) {
		return jdbc.query("select id, round_id, day_number, business_date, closed "
				+ "from business_session where round_id = ? order by day_number",
			this::mapSession, roundId);
	}

	public Session session(long id) {
		return jdbc.query("select id, round_id, day_number, business_date, closed "
				+ "from business_session where id = ?", this::mapSession, id)
			.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("영업을 찾을 수 없습니다."));
	}

	public Session emptySession() {
		return Session.createEmpty();
	}

	public Long latestActiveSessionId() {
		return jdbc.query("select id from business_session where business_date is not null "
				+ "and closed = false order by id desc limit 1",
			(rs, row) -> rs.getLong("id")).stream().findFirst().orElse(null);
	}

	public Session lockSession(long id) {
		return jdbc.query("select id, round_id, day_number, business_date, closed "
				+ "from business_session where id = ? for update", this::mapSession, id)
			.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("영업을 찾을 수 없습니다."));
	}

	@Transactional
	public long createCamp(int year, Season season) {
		validateCampChoice(year, season);
		long campId = jdbc.queryForObject("insert into camp (name, camp_year, season) values (?, ?, ?) returning id",
			Long.class, campName(year, season), year, season.name());
		for (int number = 1; number <= 3; number++) {
			long roundId = jdbc.queryForObject(
				"insert into camp_round (camp_id, name) values (?, ?) returning id",
				Long.class, campId, number + "차 캠프");
			prepareThreeDays(roundId);
		}
		return campId;
	}

	@Transactional
	public void deleteCamp(long id) {
		if (jdbc.queryForList("select id from camp where id = ? for update", Long.class, id).isEmpty())
			throw new IllegalArgumentException("캠프를 찾을 수 없습니다.");
		for (Round round : rounds(id))
			deleteRound(id, round.id());
		jdbc.update("delete from camp where id = ?", id);
	}

	@Transactional
	public long createNextRound(long campId) {
		lockCamp(campId);
		int nextNumber = rounds(campId).size() + 1;
		for (int attempt = 0; attempt < 100; attempt++, nextNumber++) {
			Long roundId = jdbc.query("insert into camp_round (camp_id, name) values (?, ?) "
						+ "on conflict (camp_id, name) do nothing returning id",
					(rs, row) -> rs.getLong("id"), campId, nextNumber + "차 캠프")
				.stream().findFirst().orElse(null);
			if (roundId != null) {
				prepareThreeDays(roundId);
				return roundId;
			}
		}
		throw new IllegalArgumentException("새 차수를 만들 수 없습니다. 잠시 후 다시 시도해주세요.");
	}

	@Transactional
	public void changeRoundNumber(long campId, long roundId, int number) {
		if (number < 1 || number > 99)
			throw new IllegalArgumentException("차수 번호는 1부터 99까지 입력해주세요.");
		lockCamp(campId);
		if (jdbc.queryForList("select id from camp_round where id = ? and camp_id = ? for update",
			Long.class, roundId, campId).isEmpty())
			throw new IllegalArgumentException("차수 캠프를 찾을 수 없습니다.");
		String name = number + "차 캠프";
		Integer duplicate = jdbc.queryForObject("select count(*) from camp_round "
			+ "where camp_id = ? and name = ? and id <> ?", Integer.class, campId, name, roundId);
		if (duplicate != null && duplicate > 0)
			throw new IllegalArgumentException("같은 번호의 차수가 이미 있습니다.");
		try {
			jdbc.update("update camp_round set name = ? where id = ?", name, roundId);
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("같은 번호의 차수가 이미 있습니다.", ex);
		}
	}

	@Transactional
	public void deleteRound(long campId, long roundId) {
		lockCamp(campId);
		if (jdbc.queryForList("select id from camp_round where id = ? and camp_id = ? for update",
			Long.class, roundId, campId).isEmpty())
			throw new IllegalArgumentException("차수 캠프를 찾을 수 없습니다.");
		jdbc.queryForList("select id from business_session where round_id = ? order by id for update",
			Long.class, roundId);
		jdbc.update("delete from sale_line where sale_id in "
			+ "(select id from sale where session_id in "
			+ "(select id from business_session where round_id = ?))", roundId);
		jdbc.update("delete from sale where session_id in "
			+ "(select id from business_session where round_id = ?)", roundId);
		jdbc.update("delete from business_session where round_id = ?", roundId);
		jdbc.update("delete from camp_round where id = ?", roundId);
	}

	@Transactional
	public long startSession(long sessionId) {
		Session planned = session(sessionId);
		if (jdbc.queryForList("select id from camp_round where id = ? for update", Long.class,
			planned.roundId()).isEmpty())
			throw new IllegalArgumentException("차수 캠프를 찾을 수 없습니다.");
		Session current = lockSession(sessionId);
		if (current.closed())
			throw new IllegalArgumentException("이미 마감된 영업입니다.");
		if (current.started())
			return sessionId;
		if (!receiptAccount().complete())
			throw new IllegalArgumentException("기본 영수증 계좌 정보를 먼저 입력해주세요.");
		if (latestActiveSessionId() != null)
			throw new IllegalArgumentException("진행 중인 영업을 먼저 마감해주세요.");
		try {
			jdbc.update("update business_session set business_date = ? where id = ?",
				Date.valueOf(LocalDate.now(ZoneId.of("Asia/Seoul"))), sessionId);
		} catch (DataIntegrityViolationException ex) {
			throw new IllegalArgumentException("진행 중인 영업을 먼저 마감해주세요.", ex);
		}
		return sessionId;
	}

	@Transactional
	public void closeSession(long id) {
		Session session = lockSession(id);
		if (!session.started())
			throw new IllegalArgumentException("시작 전인 영업은 마감할 수 없습니다.");
		if (session.closed())
			throw new IllegalArgumentException("이미 종료된 영업입니다.");
		jdbc.update("update business_session set closed = true where id = ?", id);
	}

	private Session mapSession(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		Date businessDate = rs.getDate("business_date");
		return new Session(rs.getLong("id"), rs.getLong("round_id"), rs.getInt("day_number"),
			businessDate == null ? null : businessDate.toLocalDate(), rs.getBoolean("closed"));
	}

	private Camp mapCamp(java.sql.ResultSet rs) throws java.sql.SQLException {
		String season = rs.getString("season");
		return new Camp(rs.getLong("id"), rs.getString("name"),
			(Integer)rs.getObject("camp_year"), season == null ? null : Season.valueOf(season));
	}

	private void lockCamp(long campId) {
		if (jdbc.queryForList("select id from camp where id = ? for update", Long.class, campId).isEmpty())
			throw new IllegalArgumentException("캠프를 찾을 수 없습니다.");
	}

	private void validateCampChoice(int year, Season season) {
		if (year < 2000 || year > 2099)
			throw new IllegalArgumentException("연도는 2000년부터 2099년까지 선택해주세요.");
		if (season != Season.SUMMER && season != Season.WINTER)
			throw new IllegalArgumentException("여름 또는 겨울 캠프를 선택해주세요.");
		Integer duplicate = jdbc.queryForObject("select count(*) from camp where camp_year = ? and season = ?",
			Integer.class, year, season.name());
		if (duplicate != null && duplicate > 0)
			throw new IllegalArgumentException("해당 연도와 계절의 캠프가 이미 있습니다.");
	}

	private String campName(int year, Season season) {
		return year + "년 " + season.getLabel() + " 캠프";
	}

	private void prepareThreeDays(long roundId) {
		jdbc.update("insert into business_session (round_id, day_number) "
			+ "select ?, day_number from generate_series(1, 3) as days(day_number)", roundId);
	}

}
