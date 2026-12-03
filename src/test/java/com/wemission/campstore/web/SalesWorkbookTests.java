package com.wemission.campstore.web;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.wemission.campstore.ordering.application.StoreQueryService;

import static org.assertj.core.api.Assertions.assertThat;

class SalesWorkbookTests {
	@Test
	void exportsSummaryAndOrderLinesAsExcelWorkbook() throws Exception {
		var session = new StoreQueryService.SalesSession(7, "2026년 겨울 캠프", "1차 캠프", 2,
			LocalDate.of(2026, 12, 2));
		var dashboard = new StoreQueryService.Dashboard(BigDecimal.valueOf(3500), 1, 2,
			BigDecimal.valueOf(3500), BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of());
		var lines = List.of(new StoreQueryService.SalesLine(12, "2026-12-02 14:30:00",
			"ACCOUNT_TRANSFER", "아이스 커피 (샷 추가)", 1750, 2));
		var output = new ByteArrayOutputStream();

		SalesWorkbook.write(output, session, dashboard, lines);

		try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
			assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
			assertThat(workbook.getSheet("매출 요약").getRow(4).getCell(1).getNumericCellValue())
				.isEqualTo(3500);
			var order = workbook.getSheet("주문 내역").getRow(1);
			assertThat(order.getCell(0).getNumericCellValue()).isEqualTo(12);
			assertThat(order.getCell(2).getStringCellValue()).isEqualTo("계좌이체");
			assertThat(order.getCell(3).getStringCellValue()).isEqualTo("아이스 커피 (샷 추가)");
			assertThat(order.getCell(6).getNumericCellValue()).isEqualTo(3500);
		}
	}
}
