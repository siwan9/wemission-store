package com.wemission.campstore.web;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import com.wemission.campstore.ordering.application.StoreQueryService;

@Controller
public class ReceiptController {
	private final ReceiptService receipts;
	private final StoreQueryService queries;

	public ReceiptController(ReceiptService receipts, StoreQueryService queries) {
		this.receipts = receipts;
		this.queries = queries;
	}

	@GetMapping("/order-history")
	String list(@RequestParam(required = false) Long sessionId,
		@RequestParam(defaultValue = "1") int page,
		@RequestParam(defaultValue = "false") boolean memosOnly, Model model) {
		var sessions = queries.orderSessions();
		var selected = sessions.stream().filter(session -> sessionId != null && session.id() == sessionId)
			.findFirst().orElse(sessions.isEmpty() ? null : sessions.get(0));
		var historyPage = selected == null ? null : receipts.page(selected.id(), page, memosOnly);
		model.addAttribute("orderSessions", sessions);
		model.addAttribute("selectedSession", selected);
		model.addAttribute("receipts", historyPage == null ? List.of() : historyPage.orders());
		model.addAttribute("memosOnly", memosOnly);
		model.addAttribute("currentPage", historyPage == null ? 1 : historyPage.page());
		model.addAttribute("totalPages", historyPage == null ? 1 : historyPage.totalPages());
		model.addAttribute("totalCount", historyPage == null ? 0 : historyPage.totalCount());
		return "receipts";
	}

	@GetMapping("/sessions/{sessionId}/receipts")
	String legacyList(@PathVariable long sessionId) {
		return "redirect:/order-history?sessionId=" + sessionId;
	}

	@GetMapping("/sessions/{sessionId}/orders/{orderId}/receipt")
	String receipt(@PathVariable long sessionId, @PathVariable UUID orderId,
		@RequestParam(defaultValue = "1") int copies,
		@RequestParam(defaultValue = "false") boolean autoPrint, Model model) {
		if (copies < 1 || copies > 5)
			throw new IllegalArgumentException("영수증 출력 매수는 1~5장이어야 합니다.");
		model.addAttribute("receipt", receipts.receipt(sessionId, orderId));
		model.addAttribute("copyNumbers", IntStream.rangeClosed(1, copies).boxed().toList());
		model.addAttribute("autoPrint", autoPrint);
		return "receipt";
	}
}
