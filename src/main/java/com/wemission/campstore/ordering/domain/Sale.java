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
	@Column(name = "receipt_account_info", nullable = false, length = 240)
	private String receiptAccountInfo;
	@Column(nullable = false, length = 500)
	private String memo;

	@OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<SaleLine> lines = new ArrayList<>();

	protected Sale() {
	}

	public Sale(UUID token, BusinessDay day, long sessionId, int orderNumber,
		PaymentMethod paymentMethod, List<OrderLine> items) {
		this(token, day, sessionId, orderNumber, paymentMethod, items, false);
	}

	public Sale(UUID token, BusinessDay day, long sessionId, int orderNumber,
		PaymentMethod paymentMethod, List<OrderLine> items, boolean immediatePickup) {
		this(token, day, sessionId, orderNumber, paymentMethod, items, immediatePickup, "");
	}

	public Sale(UUID token, BusinessDay day, long sessionId, int orderNumber,
		PaymentMethod paymentMethod, List<OrderLine> items,
		boolean immediatePickup, String receiptAccountInfo) {
		this(token, day, sessionId, orderNumber, paymentMethod, items, immediatePickup, receiptAccountInfo, "");
	}

	public Sale(UUID token, BusinessDay day, long sessionId, int orderNumber,
		PaymentMethod paymentMethod, List<OrderLine> items,
		boolean immediatePickup, String receiptAccountInfo, String memo) {
		if (items.isEmpty())
			throw new IllegalArgumentException("메뉴를 하나 이상 선택해주세요.");
		id = token.toString();
		businessDay = day;
		this.sessionId = sessionId;
		this.orderNumber = orderNumber;
		status = immediatePickup ? SaleStatus.PICKED_UP : SaleStatus.COOKING;
		this.paymentMethod = paymentMethod;
		this.receiptAccountInfo = receiptAccountInfo == null ? "" : receiptAccountInfo;
		this.memo = normalizeMemo(memo);
		createdAt = OffsetDateTime.now(ZoneOffset.UTC);
		total = items.stream().mapToLong(OrderLine::subtotal).reduce(0L, Math::addExact);
		items.forEach(line -> lines.add(new SaleLine(this, line)));
	}

	public static String normalizeMemo(String memo) {
		String value = memo == null ? "" : memo.trim();
		if (value.length() > 500)
			throw new IllegalArgumentException("주문 메모는 500자 이하로 입력해주세요.");
		return value;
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

	public String getMemo() {
		return memo;
	}
}
