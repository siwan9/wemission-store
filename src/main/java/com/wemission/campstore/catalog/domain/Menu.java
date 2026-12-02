package com.wemission.campstore.catalog.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "menu")
public class Menu {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String name;
	private int price;
	private boolean active = true;
	private boolean deleted;

	protected Menu() {
	}

	public Menu(long id, String name, int price) {
		if (price < 0)
			throw new IllegalArgumentException("가격은 0원 이상이어야 합니다.");
		this.id = id;
		this.name = name;
		this.price = price;
	}

	public long id() {
		return id;
	}

	public String name() {
		return name;
	}

	public int price() {
		return price;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public int getPrice() {
		return price;
	}
}
