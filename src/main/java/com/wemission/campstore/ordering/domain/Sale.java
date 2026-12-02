package com.wemission.campstore.ordering.domain;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "sale")
public class Sale {
	@Id
	@Column(length = 36)
	private String id;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "day")
	private BusinessDay businessDay;
	@Column(name = "session_id", nullable = false)
	private long sessionId;
	@Column(name = "order_number", nullable = false)
	private int orderNumber;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private SaleStatus status;
	@Enumerated(EnumType.STRING)
	@Column(name = "payment_method", nullable = false, length = 20)
	private PaymentMethod paymentMethod;
	private OffsetDateTime createdAt;
	private long total;

	@OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<SaleLine> lines = new ArrayList<>();

	protected Sale() {
	}

	public Sale(UUID token, BusinessDay day, long sessionId, int orderNumber,
		PaymentMethod paymentMethod, List<OrderLine> items) {
		if (items.isEmpty())
			throw new IllegalArgumentException("메뉴를 하나 이상 선택해주세요.");
		id = token.toString();
		businessDay = day;
		this.sessionId = sessionId;
		this.orderNumber = orderNumber;
		status = SaleStatus.COOKING;
		this.paymentMethod = paymentMethod;
		createdAt = OffsetDateTime.now(ZoneOffset.UTC);
		total = items.stream().mapToLong(OrderLine::subtotal).reduce(0L, Math::addExact);
		items.forEach(line -> lines.add(new SaleLine(this, line)));
	}

	public String getId() {
		return id;
	}

	public long getTotal() {
		return total;
	}

	public int getOrderNumber() {
		return orderNumber;
	}

	public PaymentMethod getPaymentMethod() {
		return paymentMethod;
	}
}
