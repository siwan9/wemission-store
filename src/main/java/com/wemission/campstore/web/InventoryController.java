package com.wemission.campstore.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.wemission.campstore.catalog.application.InventoryService;

@Controller
public class InventoryController {
	private final InventoryService inventory;

	public InventoryController(InventoryService inventory) {
		this.inventory = inventory;
	}

	@GetMapping("/inventory")
	String page(Model model) {
		var items = inventory.items();
		model.addAttribute("items", items);
		model.addAttribute("categories", items.stream()
			.map(item -> new InventoryService.StockCategory(item.categoryId(), item.categoryName()))
			.distinct().toList());
		return "inventory";
	}

	@PostMapping("/inventory/{menuId}/quantity")
	String setQuantity(@PathVariable long menuId, @RequestParam int quantity,
		@RequestParam int expectedQuantity, RedirectAttributes flash) {
		inventory.setQuantity(menuId, quantity, expectedQuantity);
		flash.addFlashAttribute("message", "재고 수량을 저장했습니다.");
		return "redirect:/inventory";
	}

	@PostMapping("/inventory/{menuId}/sold-out")
	String setSoldOut(@PathVariable long menuId,
		@RequestParam(defaultValue = "false") boolean soldOut, RedirectAttributes flash) {
		inventory.setSoldOut(menuId, soldOut);
		flash.addFlashAttribute("message", soldOut ? "품절로 표시했습니다." : "판매 가능으로 바꿨습니다.");
		return "redirect:/inventory";
	}

	@PostMapping("/inventory/{menuId}/managed")
	String setManaged(@PathVariable long menuId,
		@RequestParam(defaultValue = "false") boolean managed) {
		inventory.setManaged(menuId, managed);
		return "redirect:/inventory";
	}

	@PostMapping("/inventory/{menuId}/adjust")
	String adjust(@PathVariable long menuId, @RequestParam int quantity,
		@RequestParam String direction, RedirectAttributes flash) {
		if (quantity < 1 || quantity > 1_000_000)
			throw new IllegalArgumentException("변경 수량은 1~1,000,000개여야 합니다.");
		int change = switch (direction) {
			case "add" -> quantity;
			case "remove" -> -quantity;
			default -> throw new IllegalArgumentException("재고 변경 방식을 선택해주세요.");
		};
		inventory.adjust(menuId, change);
		flash.addFlashAttribute("message", "재고 " + quantity + "개를 "
			+ (change > 0 ? "추가했습니다." : "차감했습니다."));
		return "redirect:/inventory";
	}

	@ExceptionHandler(IllegalArgumentException.class)
	String inventoryError(IllegalArgumentException error, RedirectAttributes flash) {
		flash.addFlashAttribute("error", error.getMessage());
		return "redirect:/inventory";
	}
}
