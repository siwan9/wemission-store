package com.wemission.campstore.ordering.domain;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "business_day")
public class BusinessDay {
	@Id
	private LocalDate day;
	private boolean closed;

	protected BusinessDay() {
	}

	public boolean isClosed() {
		return closed;
	}

	public void close() {
		closed = true;
	}
}

