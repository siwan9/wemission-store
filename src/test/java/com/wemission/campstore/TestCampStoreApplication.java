package com.wemission.campstore;

import org.springframework.boot.SpringApplication;

public class TestCampStoreApplication {

	public static void main(String[] args) {
		SpringApplication.from(CampStoreApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
