package com.wemission.campstore.ordering.domain;

import java.util.List;

import com.wemission.campstore.catalog.domain.Menu;

public record OrderLine(Menu menu, int quantity, List<Long> optionIds) {
	public OrderLine(Menu menu, int quantity) {
		this(menu, quantity, List.of());
	}

	public OrderLine {
		if (quantity < 1 || quantity > 99)
			throw new IllegalArgumentException("수량은 1~99개여야 합니다.");
		optionIds = List.copyOf(optionIds);
	}

	public long subtotal() {
		return Math.multiplyExact((long)menu.price(), quantity);
	}
}

