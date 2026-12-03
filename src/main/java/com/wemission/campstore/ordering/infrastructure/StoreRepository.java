package com.wemission.campstore.ordering.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.wemission.campstore.catalog.domain.Menu;
import com.wemission.campstore.ordering.domain.BusinessDay;
import com.wemission.campstore.ordering.domain.Sale;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

@Repository
public class StoreRepository {
	@PersistenceContext
	private EntityManager em;

	public List<Menu> menus() {
		return em.createQuery("select m from Menu m where m.active = true and m.deleted = false order by m.id",
			Menu.class)
			.getResultList();
	}

	@SuppressWarnings("unchecked")
	public List<Menu> menusForSession(long sessionId) {
		return em.createNativeQuery("select m.* from menu m "
				+ "where exists (select 1 from business_session where id = :sessionId) "
				+ "and m.active = true and m.deleted = false order by m.id",
			Menu.class)
			.setParameter("sessionId", sessionId)
			.getResultList();
	}

	public BusinessDay lockDay(LocalDate day) {
		// Upsert handles concurrent first orders; JPA has no portable insert-if-absent operation.
		em.createNativeQuery("insert into business_day(day) values (:day) on conflict (day) do nothing")
			.setParameter("day", day)
			.executeUpdate();
		return em.find(BusinessDay.class, day, LockModeType.PESSIMISTIC_WRITE);
	}

	public Optional<Sale> findSale(UUID token) {
		return Optional.ofNullable(em.find(Sale.class, token.toString()));
	}

	public void save(Sale sale) {
		em.persist(sale);
	}

	public void flush() {
		em.flush();
	}

	public int nextOrderNumber(long sessionId) {
		Number value = (Number)em.createNativeQuery(
				"select coalesce(max(order_number), 0) + 1 from sale where session_id = :sessionId")
			.setParameter("sessionId", sessionId)
			.getSingleResult();
		return value.intValue();
	}
}
