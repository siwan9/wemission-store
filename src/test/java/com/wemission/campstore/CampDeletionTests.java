package com.wemission.campstore;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.wemission.campstore.ordering.application.CampService;
import com.wemission.campstore.ordering.application.OrderService;
import com.wemission.campstore.ordering.infrastructure.StoreRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = "STORE_PIN=123456")
@Import(TestcontainersConfiguration.class)
@Transactional
class CampDeletionTests {
	@Autowired
	CampService camps;
	@Autowired
	OrderService orders;
	@Autowired
	StoreRepository repository;
	@Autowired
	JdbcTemplate jdbc;
	@PersistenceContext
	EntityManager em;

	@BeforeEach
	void setReceiptAccount() {
		camps.updateReceiptAccount("국민은행", "123-456", "위미션");
	}

	@Test
	void deletingRoundRemovesItsOrdersAndKeepsOtherRounds() {
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		long deletedRoundId = camps.rounds(campId).get(0).id();
		long retainedRoundId = camps.rounds(campId).get(1).id();
		long sessionId = camps.startSession(camps.sessions(deletedRoundId).get(0).id());
		UUID saleId = UUID.randomUUID();
		orders.place(saleId, sessionId, Map.of(repository.menus().get(0).id(), 1));
		em.flush();
		em.clear();

		camps.deleteRound(campId, deletedRoundId);

		assertEquals(2, camps.rounds(campId).size());
		assertEquals(retainedRoundId, camps.rounds(campId).get(0).id());
		assertEquals("2차 캠프", camps.rounds(campId).get(0).name());
		assertEquals(0, jdbc.queryForObject("select count(*) from sale where id = ?", Integer.class,
			saleId.toString()));
		assertEquals(0, jdbc.queryForObject("select count(*) from sale_line where sale_id = ?",
			Integer.class, saleId.toString()));
	}

	@Test
	void roundNumberCanBeChangedAfterDeletingMiddleRoundWithoutMovingOrders() {
		long campId = camps.createCamp(2026, CampService.Season.SUMMER);
		long middleRoundId = camps.rounds(campId).get(1).id();
		long lastRoundId = camps.rounds(campId).get(2).id();
		long sessionId = camps.startSession(camps.sessions(lastRoundId).get(0).id());
		UUID saleId = UUID.randomUUID();
		orders.place(saleId, sessionId, Map.of(repository.menus().get(0).id(), 1));
		em.flush();
		em.clear();

		camps.deleteRound(campId, middleRoundId);
		assertEquals("3차 캠프", camps.round(lastRoundId).name());
		assertEquals(1, jdbc.queryForObject("select count(*) from sale where id = ?", Integer.class,
			saleId.toString()));

		camps.changeRoundNumber(campId, lastRoundId, 2);
		assertEquals("2차 캠프", camps.round(lastRoundId).name());
		assertEquals(lastRoundId, camps.session(sessionId).roundId());
		assertEquals(1, jdbc.queryForObject("select count(*) from sale where id = ?", Integer.class,
			saleId.toString()));
		assertEquals("3차 캠프", camps.round(camps.createNextRound(campId)).name());
		assertThrows(IllegalArgumentException.class,
			() -> camps.changeRoundNumber(campId, lastRoundId, 1));
	}

	@Test
	void deletingCampRemovesItsHierarchy() {
		long campId = camps.createCamp(2026, CampService.Season.WINTER);
		long roundId = camps.rounds(campId).get(0).id();
		long sessionId = camps.startSession(camps.sessions(roundId).get(0).id());

		camps.deleteCamp(campId);

		assertEquals(0, jdbc.queryForObject("select count(*) from camp where id = ?", Integer.class, campId));
		assertEquals(0, jdbc.queryForObject("select count(*) from camp_round where id = ?", Integer.class, roundId));
		assertEquals(0, jdbc.queryForObject("select count(*) from business_session where id = ?",
			Integer.class, sessionId));
	}
}
