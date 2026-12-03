package com.wemission.campstore.web;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;

class ReceiptTemplateTests {
	@Test
	void receiptShowsOrderAndRepeatsForSelectedCopyCount() {
		var resolver = new ClassLoaderTemplateResolver();
		resolver.setPrefix("templates/");
		resolver.setSuffix(".html");
		resolver.setTemplateMode("HTML");
		var engine = new SpringTemplateEngine();
		engine.setTemplateResolver(resolver);
		var context = new Context();
		context.setVariable("receipt", new ReceiptService.Receipt(UUID.randomUUID(), 12,
			"2026.12.02 14:30", 3000, "계좌이체", "수령 완료",
			"국민은행 1234 · 위미션", List.of(new ReceiptService.ReceiptItem("생수", 1000, 3))));
		context.setVariable("copyNumbers", List.of(1, 2));
		context.setVariable("autoPrint", false);

		String html = engine.process("receipt", context);

		assertThat(html).contains("#12", "생수", "3,000원", "국민은행 1234 · 위미션");
		assertThat(html.split("class=\"receipt-paper\"", -1)).hasSize(3);
	}
}
