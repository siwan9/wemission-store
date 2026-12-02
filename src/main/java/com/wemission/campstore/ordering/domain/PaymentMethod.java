package com.wemission.campstore.ordering.domain;

public enum PaymentMethod {
	ACCOUNT_TRANSFER("계좌이체"),
	CASH("현금"),
	UNSPECIFIED("미기록");

	private final String label;

	PaymentMethod(String label) {
		this.label = label;
	}

	public String getLabel() {
		return label;
	}
}
