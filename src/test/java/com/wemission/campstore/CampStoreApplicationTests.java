package com.wemission.campstore;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "STORE_PIN=123456")
class CampStoreApplicationTests {

	@Test
	void contextLoads() {
	}

}
