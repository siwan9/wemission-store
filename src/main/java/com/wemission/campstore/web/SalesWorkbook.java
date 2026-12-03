package com.wemission.campstore.web;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import com.wemission.campstore.ordering.application.StoreQueryService;
import com.wemission.campstore.ordering.domain.PaymentMethod;

final class SalesWorkbook {
	private SalesWorkbook() {
	}

	static void write(OutputStream output, StoreQueryService.SalesSession session,
		StoreQueryService.Dashboard dashboard, List<StoreQueryService.SalesLine> lines) throws IOException {
		try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
			workbook.setCompressTempFiles(true);
			CellStyle header = workbook.createCellStyle();
			header.setFillForegroundColor(IndexedColors.DARK_GREEN.getIndex());
			header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
			var font = workbook.createFont();
			font.setBold(true);
			font.setColor(IndexedColors.WHITE.getIndex());
			header.setFont(font);

			writeSummary(workbook, header, session, dashboard);
			writeLines(workbook, header, lines);
			workbook.write(output);
		}
	}

	private static void writeSummary(Workbook workbook, CellStyle header,
		StoreQueryService.SalesSession session, StoreQueryService.Dashboard dashboard) {
		Sheet sheet = workbook.createSheet("매출 요약");
		sheet.setColumnWidth(0, 22 * 256);
		sheet.setColumnWidth(1, 36 * 256);
		writeHeader(sheet.createRow(0), header, "항목", "내용");
		writeText(sheet, 1, "캠프", session.campName());
		writeText(sheet, 2, "차수", session.roundName());
		writeText(sheet, 3, "영업", session.dayNumber() + "일차 · " + session.date());
		writeNumber(sheet, 4, "총 매출 (원)", dashboard.total().doubleValue());
		writeNumber(sheet, 5, "주문 수 (건)", dashboard.count());
		writeNumber(sheet, 6, "판매 수량 (개)", dashboard.quantity());
		writeNumber(sheet, 7, "계좌이체 (원)", dashboard.accountTransfer().doubleValue());
		writeNumber(sheet, 8, "현금 (원)", dashboard.cash().doubleValue());
		writeNumber(sheet, 9, "미기록 (원)", dashboard.unspecified().doubleValue());
	}

	private static void writeLines(Workbook workbook, CellStyle header,
		List<StoreQueryService.SalesLine> lines) {
		Sheet sheet = workbook.createSheet("주문 내역");
		sheet.createFreezePane(0, 1);
		int[] widths = { 12, 22, 15, 42, 16, 12, 18 };
		for (int column = 0; column < widths.length; column++)
			sheet.setColumnWidth(column, widths[column] * 256);
		writeHeader(sheet.createRow(0), header,
			"주문번호", "주문시각", "결제방법", "메뉴·옵션", "단가 (원)", "수량", "금액 (원)");
		int rowNumber = 1;
		for (var line : lines) {
			Row row = sheet.createRow(rowNumber++);
			row.createCell(0).setCellValue(line.orderNumber());
			row.createCell(1).setCellValue(line.createdAt());
			row.createCell(2).setCellValue(PaymentMethod.valueOf(line.paymentMethod()).getLabel());
			row.createCell(3).setCellValue(line.menuName());
			row.createCell(4).setCellValue(line.unitPrice());
			row.createCell(5).setCellValue(line.quantity());
			row.createCell(6).setCellValue(line.amount());
		}
	}

	private static void writeHeader(Row row, CellStyle style, String... labels) {
		for (int index = 0; index < labels.length; index++) {
			var cell = row.createCell(index);
			cell.setCellValue(labels[index]);
			cell.setCellStyle(style);
		}
	}

	private static void writeText(Sheet sheet, int rowNumber, String label, String value) {
		Row row = sheet.createRow(rowNumber);
		row.createCell(0).setCellValue(label);
		row.createCell(1).setCellValue(value);
	}

	private static void writeNumber(Sheet sheet, int rowNumber, String label, double value) {
		Row row = sheet.createRow(rowNumber);
		row.createCell(0).setCellValue(label);
		row.createCell(1).setCellValue(value);
	}
}
