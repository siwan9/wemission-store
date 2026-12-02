package com.wemission.campstore.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "sale_line")
public class SaleLine {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "sale_id")
	private Sale sale;
	@Column(length = 1000)
	private String name;
	@Column(name = "option_ids", nullable = false, columnDefinition = "text")
	private String optionIds;
	private int price;
	private int quantity;

	protected SaleLine() {
	}

	SaleLine(Sale sale, OrderLine line) {
		this.sale = sale;
		menuId = line.menu().id();
		name = line.menu().name();
		optionIds = line.optionIds().stream().map(String::valueOf)
			.collect(java.util.stream.Collectors.joining(","));
		price = line.menu().price();
		quantity = line.quantity();
	}

	@Column(name = "menu_id", nullable = false)
	private long menuId;
}
