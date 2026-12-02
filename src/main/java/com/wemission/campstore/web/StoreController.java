package com.wemission.campstore.web;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.wemission.campstore.catalog.application.MenuService;
import com.wemission.campstore.ordering.application.CampService;
import com.wemission.campstore.ordering.application.KitchenService;
import com.wemission.campstore.ordering.application.OrderService;
import com.wemission.campstore.ordering.application.StoreQueryService;
import com.wemission.campstore.ordering.domain.PaymentMethod;
import com.wemission.campstore.ordering.domain.SaleStatus;

@Controller
public class StoreController {
	private final CampService camps;
	private final StoreQueryService queries;
	private final OrderService orders;
	private final MenuService menus;
	private final KitchenService kitchen;

	public StoreController(CampService camps, StoreQueryService queries, OrderService orders,
		MenuService menus, KitchenService kitchen) {
		this.camps = camps;
		this.queries = queries;
		this.orders = orders;
		this.menus = menus;
		this.kitchen = kitchen;
	}

	@GetMapping("/login")
	String login() {
		return "login";
	}

	@GetMapping("/")
	String home() {
		return "redirect:/workspace";
	}

	@GetMapping("/workspace")
	String workspace(@RequestParam(defaultValue = "order") String tab, Model model) {
		String selected = switch (tab) {
			case "camps", "sales", "menus", "kitchen", "display" -> tab;
			default -> "order";
		};
		String view = switch (selected) {
			case "camps" -> "/camps";
			case "sales" -> "/workspace/sales";
			case "menus" -> "/menus";
			case "kitchen" -> "/kitchen";
			case "display" -> "/display";
			default -> "/workspace/order";
		};
		model.addAttribute("selectedTab", selected);
		model.addAttribute("initialView", view);
		return "workspace";
	}

	@GetMapping("/workspace/order")
	String workspaceOrder(HttpSession browserSession) {
		Long sessionId = selectedSessionId(browserSession);
		if (sessionId != null)
			return "redirect:/sessions/" + sessionId + "/orders";
		return "redirect:/camps";
	}

	@GetMapping("/workspace/sales")
	String workspaceSales(HttpSession browserSession) {
		return sales(browserSession);
	}

	@GetMapping("/camps")
	String camps(Model model) {
		int currentYear = LocalDate.now(ZoneId.of("Asia/Seoul")).getYear();
		var groups = camps.groupedOverview();
		model.addAttribute("currentYear", currentYear);
		model.addAttribute("creationYears", IntStream.rangeClosed(currentYear - 1, currentYear + 1)
			.boxed().sorted(Comparator.reverseOrder()).toList());
		model.addAttribute("seasons", new CampService.Season[] {
			CampService.Season.SUMMER, CampService.Season.WINTER
		});
		model.addAttribute("campGroups", groups);
		model.addAttribute("activeSessionId", camps.latestActiveSessionId());
		return "camps";
	}

	@PostMapping("/camps")
	String createCamp(@RequestParam int year, @RequestParam CampService.Season season) {
		camps.createCamp(year, season);
		return "redirect:/camps";
	}

	@PostMapping("/camps/{campId}/delete")
	String deleteCamp(@PathVariable long campId) {
		camps.deleteCamp(campId);
		return "redirect:/camps";
	}

	@GetMapping("/camps/{campId}")
	String camp(@PathVariable long campId) {
		camps.camp(campId);
		return "redirect:/camps#camp-" + campId;
	}

	@PostMapping("/camps/{campId}/rounds")
	String createRound(@PathVariable long campId) {
		camps.createNextRound(campId);
		return "redirect:/camps#camp-" + campId;
	}

	@PostMapping("/camps/{campId}/rounds/{roundId}/number")
	String changeRoundNumber(@PathVariable long campId, @PathVariable long roundId,
		@RequestParam int number) {
		camps.changeRoundNumber(campId, roundId, number);
		return "redirect:/camps#round-" + roundId;
	}

	@PostMapping("/camps/{campId}/rounds/{roundId}/delete")
	String deleteRound(@PathVariable long campId, @PathVariable long roundId) {
		camps.deleteRound(campId, roundId);
		return "redirect:/camps#camp-" + campId;
	}

	@GetMapping("/rounds/{roundId}")
	String round(@PathVariable long roundId) {
		camps.round(roundId);
		return "redirect:/camps#round-" + roundId;
	}

	@PostMapping("/sessions/{sessionId}/start")
	String startSession(@PathVariable long sessionId, HttpSession browserSession) {
		long id = camps.startSession(sessionId);
		browserSession.setAttribute("selectedSessionId", id);
		return "redirect:/sessions/" + id + "/orders";
	}

	@GetMapping("/sessions/{sessionId}/orders")
	String orderPage(@PathVariable long sessionId, @RequestParam(required = false) UUID selectedOrder,
		Model model, HttpSession browserSession) {
		var businessSession = camps.session(sessionId);
		if (!businessSession.started())
			return "redirect:/camps";
		if (businessSession.closed())
			return "redirect:/sessions/" + sessionId + "/dashboard";
		browserSession.setAttribute("selectedSessionId", sessionId);
		var round = camps.round(businessSession.roundId());
		model.addAttribute("camp", camps.camp(round.campId()));
		model.addAttribute("round", round);
		model.addAttribute("businessSession", businessSession);
		var orderMenuGroups = menus.groupsForSessionIncludingEmpty(sessionId);
		model.addAttribute("menuGroups", orderMenuGroups);
		model.addAttribute("hasOrderMenus", orderMenuGroups.stream().anyMatch(group -> !group.menus().isEmpty()));
		model.addAttribute("sharedOptions", menus.sharedOptions());
		model.addAttribute("categories", menus.categories());
		model.addAttribute("managedMenuGroups", menus.groupsForCamp(round.campId()));
		var visibleOrders = Stream.concat(
			kitchen.orders(sessionId, SaleStatus.COOKING).stream(),
			kitchen.orders(sessionId, SaleStatus.COMPLETED).stream())
			.sorted(Comparator.comparingInt(KitchenService.OrderCard::orderNumber).reversed())
			.toList();
		model.addAttribute("orders", visibleOrders);
		model.addAttribute("selectedOrder", selectedOrder);
		model.addAttribute("token", UUID.randomUUID());
		return "order";
	}

	@GetMapping("/sessions/{sessionId}/management/fragment")
	String orderManagementFragment(@PathVariable long sessionId, Model model) {
		var businessSession = camps.session(sessionId);
		var round = camps.round(businessSession.roundId());
		model.addAttribute("businessSession", businessSession);
		model.addAttribute("camp", camps.camp(round.campId()));
		model.addAttribute("categories", menus.categories());
		model.addAttribute("managedMenuGroups", menus.groupsForCamp(round.campId()));
		model.addAttribute("sharedOptions", menus.sharedOptions());
		return "fragments/order-management :: panels";
	}

	@GetMapping("/sessions/{sessionId}/menus/fragment")
	String orderMenuFragment(@PathVariable long sessionId, Model model) {
		var businessSession = camps.session(sessionId);
		if (!businessSession.started() || businessSession.closed())
			throw new IllegalArgumentException("진행 중인 영업이 아닙니다.");
		model.addAttribute("businessSession", businessSession);
		model.addAttribute("camp", camps.camp(camps.round(businessSession.roundId()).campId()));
		var orderMenuGroups = menus.groupsForSessionIncludingEmpty(sessionId);
		model.addAttribute("menuGroups", orderMenuGroups);
		model.addAttribute("hasOrderMenus", orderMenuGroups.stream().anyMatch(group -> !group.menus().isEmpty()));
		model.addAttribute("sharedOptions", menus.sharedOptions());
		return "order :: menuPanel";
	}

	@PostMapping("/sessions/{sessionId}/orders")
	String order(@PathVariable long sessionId, @RequestParam UUID token,
		@RequestParam PaymentMethod paymentMethod,
		@RequestParam MultiValueMap<String, String> params, RedirectAttributes flash) {
		var items = params.keySet().stream()
			.filter(key -> key.matches("item_\\d+_menu"))
			.map(key -> Integer.parseInt(key.substring(5, key.length() - 5)))
			.sorted()
			.map(index -> new OrderService.OrderItem(
				Long.parseLong(params.getFirst("item_" + index + "_menu")),
				Integer.parseInt(params.getFirst("item_" + index + "_quantity")),
				params.getOrDefault("item_" + index + "_option", List.of())
					.stream().map(Long::parseLong).toList()))
			.toList();
		int orderNumber = orders.placeItems(token, sessionId, items, paymentMethod);
		flash.addFlashAttribute("message", orderNumber + "번 주문을 기록했습니다.");
		return "redirect:/sessions/" + sessionId + "/orders";
	}

	@PostMapping("/sessions/{sessionId}/orders/{orderId}/revise")
	String reviseOrderFromRegister(@PathVariable long sessionId, @PathVariable UUID orderId,
		@RequestParam(required = false) Long addMenuId,
		@RequestParam(defaultValue = "1") int addQuantity, @RequestParam Map<String, String> params,
		RedirectAttributes flash) {
		if (kitchen.allOrders(sessionId).stream().noneMatch(order -> order.id().equals(orderId)))
			throw new IllegalArgumentException("주문을 찾을 수 없습니다.");
		var quantities = new HashMap<Long, Integer>();
		params.forEach((key, value) -> {
			if (key.startsWith("qty_"))
				quantities.put(Long.parseLong(key.substring(4)), Integer.parseInt(value));
		});
		long difference = kitchen.reviseLines(orderId, quantities, addMenuId, addQuantity);
		flash.addFlashAttribute("message", difference == 0 ? "주문을 수정했습니다. 차액은 없습니다."
			: "주문을 수정했습니다. " + (difference > 0 ? "추가로 받을 금액: " : "돌려줄 금액: ")
				+ String.format("%,d", Math.abs(difference)) + "원");
		return "redirect:/sessions/" + sessionId + "/orders?selectedOrder=" + orderId;
	}

	@PostMapping("/sessions/{sessionId}/orders/{orderId}/revise-cart")
	String reviseOrderFromCart(@PathVariable long sessionId, @PathVariable UUID orderId,
		@RequestParam MultiValueMap<String, String> params, RedirectAttributes flash) {
		var items = params.keySet().stream()
			.filter(key -> key.matches("item_\\d+_menu"))
			.map(key -> Integer.parseInt(key.substring(5, key.length() - 5)))
			.sorted()
			.map(index -> new KitchenService.CartItem(
				params.containsKey("item_" + index + "_lineId")
					? Long.parseLong(params.getFirst("item_" + index + "_lineId")) : null,
				Long.parseLong(params.getFirst("item_" + index + "_menu")),
				Integer.parseInt(params.getFirst("item_" + index + "_quantity")),
				params.getOrDefault("item_" + index + "_option", List.of())
					.stream().map(Long::parseLong).toList()))
			.toList();
		long difference = kitchen.reviseCart(orderId, sessionId, items);
		flash.addFlashAttribute("message", difference == 0 ? "주문을 수정했습니다. 차액은 없습니다."
			: "주문을 수정했습니다. " + (difference > 0 ? "추가로 받을 금액: " : "돌려줄 금액: ")
				+ String.format("%,d", Math.abs(difference)) + "원");
		return "redirect:/sessions/" + sessionId + "/orders?selectedOrder=" + orderId;
	}

	@PostMapping("/sessions/{sessionId}/orders/{orderId}/cancel")
	String cancelOrderFromRegister(@PathVariable long sessionId, @PathVariable UUID orderId,
		RedirectAttributes flash) {
		kitchen.cancelFromSession(orderId, sessionId);
		flash.addFlashAttribute("message", "주문을 취소했습니다. 매출에서 제외됩니다.");
		return "redirect:/sessions/" + sessionId + "/orders";
	}

	@GetMapping("/sessions/{sessionId}/dashboard")
	String dashboard(@PathVariable long sessionId, Model model) {
		var businessSession = camps.session(sessionId);
		if (!businessSession.started())
			return "redirect:/camps";
		var round = camps.round(businessSession.roundId());
		var dashboard = queries.dashboard(sessionId);
		model.addAttribute("camp", camps.camp(round.campId()));
		model.addAttribute("round", round);
		model.addAttribute("businessSession", businessSession);
		model.addAttribute("rows", dashboard.rows());
		model.addAttribute("total", dashboard.total());
		model.addAttribute("count", dashboard.count());
		model.addAttribute("quantity", dashboard.quantity());
		model.addAttribute("accountTransfer", dashboard.accountTransfer());
		model.addAttribute("cash", dashboard.cash());
		model.addAttribute("unspecified", dashboard.unspecified());
		model.addAttribute("hours", dashboard.hours());
		return "dashboard";
	}

	@PostMapping("/sessions/{sessionId}/close")
	String close(@PathVariable long sessionId) {
		camps.closeSession(sessionId);
		return "redirect:/camps";
	}

	@GetMapping("/sales")
	String sales(HttpSession browserSession) {
		Long sessionId = selectedSessionId(browserSession);
		return sessionId == null ? "redirect:/camps" : "redirect:/sessions/" + sessionId + "/dashboard";
	}

	@GetMapping("/menus")
	String menuPage(@RequestParam(required = false) Long campId, HttpSession browserSession, Model model) {
		var campList = camps.camps();
		Long activeSessionId = selectedSessionId(browserSession);
		Long activeCampId = activeSessionId == null ? null
			: camps.round(camps.session(activeSessionId).roundId()).campId();
		if (campId == null) {
			if (activeCampId != null)
				campId = activeCampId;
			else if (!campList.isEmpty())
				campId = campList.get(0).id();
		}
		var selectedCamp = campId == null ? null : camps.camp(campId);
		model.addAttribute("activeCampId", activeCampId);
		model.addAttribute("activeCampName", activeCampId == null ? null : camps.camp(activeCampId).name());
		model.addAttribute("camps", campList);
		model.addAttribute("selectedCamp", selectedCamp);
		model.addAttribute("categories", menus.categories());
		model.addAttribute("menuGroups", selectedCamp == null
			? java.util.List.of() : menus.groupsForCamp(selectedCamp.id()));
		model.addAttribute("sharedOptions", menus.sharedOptions());
		return "menus";
	}

	@PostMapping("/menus/categories")
	String addCategory(@RequestParam String name, @RequestParam(required = false) Long campId) {
		menus.addCategory(name);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/categories/{categoryId}")
	String renameCategory(@PathVariable long categoryId, @RequestParam String name,
		@RequestParam(required = false) Long campId) {
		menus.renameCategory(categoryId, name);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/categories/reorder")
	String reorderCategories(@RequestParam List<Long> ids,
		@RequestParam(required = false) Long campId) {
		menus.reorderCategories(ids);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/categories/{categoryId}/delete")
	String deleteCategory(@PathVariable long categoryId, @RequestParam(required = false) Long campId) {
		menus.deleteCategory(categoryId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus")
	String addMenu(@RequestParam String name, @RequestParam int price,
		@RequestParam long categoryId, @RequestParam long campId,
		@RequestParam(required = false) List<String> optionNames,
		@RequestParam(required = false) List<Integer> optionPrices) {
		var names = optionNames == null ? List.<String>of() : optionNames;
		var prices = optionPrices == null ? List.<Integer>of() : optionPrices;
		if (names.size() != prices.size())
			throw new IllegalArgumentException("옵션 이름과 추가 금액을 확인해주세요.");
		var options = new java.util.ArrayList<MenuService.OptionDraft>();
		for (int i = 0; i < names.size(); i++)
			options.add(new MenuService.OptionDraft(names.get(i), prices.get(i)));
		menus.add(name, price, categoryId, campId, options);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/{menuId}/options")
	String addMenuOption(@PathVariable long menuId, @RequestParam String name,
		@RequestParam int additionalPrice, @RequestParam long campId) {
		menus.addOption(menuId, name, additionalPrice);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/options")
	String addSharedOption(@RequestParam String name, @RequestParam int additionalPrice,
		@RequestParam(required = false) Long campId) {
		menus.addSharedOption(name, additionalPrice);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/options/{optionId}")
	String updateSharedOption(@PathVariable long optionId, @RequestParam String name,
		@RequestParam int additionalPrice, @RequestParam(required = false) Long campId) {
		menus.updateSharedOption(optionId, name, additionalPrice);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/options/{optionId}/delete")
	String deleteSharedOption(@PathVariable long optionId,
		@RequestParam(required = false) Long campId) {
		menus.deleteSharedOption(optionId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/options/swap")
	String swapSharedOptions(@RequestParam long firstId, @RequestParam long secondId,
		@RequestParam long campId) {
		menus.swapSharedOptions(firstId, secondId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/{menuId}/options/{optionId}")
	String updateMenuOption(@PathVariable long menuId, @PathVariable long optionId,
		@RequestParam String name, @RequestParam int additionalPrice, @RequestParam long campId) {
		menus.updateOption(menuId, optionId, name, additionalPrice);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/{menuId}/options/{optionId}/delete")
	String deleteMenuOption(@PathVariable long menuId, @PathVariable long optionId,
		@RequestParam long campId) {
		menus.deleteOption(menuId, optionId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/{menuId}")
	String updateMenu(@PathVariable long menuId, @RequestParam String name, @RequestParam int price,
		@RequestParam long categoryId, @RequestParam long campId) {
		menus.update(menuId, name, price, categoryId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/categories/{categoryId}/menus/reorder")
	String reorderMenus(@PathVariable long categoryId, @RequestParam List<Long> ids,
		@RequestParam long campId) {
		menus.reorderMenus(categoryId, ids);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/swap")
	String swapMenus(@RequestParam long firstId, @RequestParam long secondId,
		@RequestParam long campId) {
		menus.swapMenus(firstId, secondId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/{menuId}/toggle")
	String toggleMenu(@PathVariable long menuId, @RequestParam long campId) {
		menus.toggle(menuId);
		return menuRedirect(campId);
	}

	@ResponseBody
	@PostMapping("/menus/{menuId}/toggle/status")
	Map<String, Boolean> toggleMenuStatus(@PathVariable long menuId) {
		return Map.of("active", menus.toggle(menuId));
	}

	@PostMapping("/menus/{menuId}/delete")
	String deleteMenu(@PathVariable long menuId, @RequestParam long campId) {
		menus.delete(menuId);
		return menuRedirect(campId);
	}

	@PostMapping("/menus/{menuId}/camp")
	String setCampMenu(@PathVariable long menuId, @RequestParam long campId,
		@RequestParam boolean selected) {
		menus.setCampMenu(campId, menuId, selected);
		return menuRedirect(campId);
	}

	@GetMapping("/kitchen")
	String kitchen(@RequestParam(defaultValue = "COOKING") SaleStatus status,
		HttpSession browserSession, Model model) {
		Long sessionId = selectedSessionId(browserSession);
		var visibleOrders = sessionId == null ? java.util.List.<KitchenService.OrderCard>of()
			: kitchen.orders(sessionId, status);
		if (status == SaleStatus.COOKING)
			visibleOrders = visibleOrders.stream()
				.sorted(Comparator.comparingInt(KitchenService.OrderCard::orderNumber)).toList();
		model.addAttribute("status", status);
		model.addAttribute("currentSession", sessionId == null ? null : camps.session(sessionId));
		model.addAttribute("orders", visibleOrders);
		return "kitchen";
	}

	@GetMapping("/kitchen/orders/fragment")
	String kitchenOrdersFragment(@RequestParam(defaultValue = "COOKING") SaleStatus status,
		HttpSession browserSession, Model model) {
		kitchen(status, browserSession, model);
		return "kitchen :: orderList";
	}

	@PostMapping("/kitchen/orders/{orderId}/status")
	String changeOrderStatus(@PathVariable UUID orderId, @RequestParam SaleStatus status,
		@RequestParam(defaultValue = "COOKING") SaleStatus view, RedirectAttributes flash) {
		kitchen.changeStatus(orderId, status);
		if (status == SaleStatus.COOKING)
			flash.addFlashAttribute("message", "주문을 조리 중으로 되돌렸습니다.");
		return "redirect:/kitchen?status=" + view.name();
	}

	@GetMapping("/display")
	String display(HttpSession browserSession, Model model) {
		model.addAttribute("display", displaySnapshot(browserSession));
		return "display";
	}

	@GetMapping("/display/orders")
	@ResponseBody
	DisplaySnapshot displayOrders(HttpSession browserSession) {
		return displaySnapshot(browserSession);
	}

	public record DisplaySnapshot(String sessionLabel, List<Integer> cooking, List<Integer> completed) {
	}

	private DisplaySnapshot displaySnapshot(HttpSession browserSession) {
		Long sessionId = selectedSessionId(browserSession);
		if (sessionId == null)
			return new DisplaySnapshot("", List.of(), List.of());
		var session = camps.session(sessionId);
		return new DisplaySnapshot(session.dayNumber() + "일차 영업 · " + session.date(),
			kitchen.orderNumbers(sessionId, SaleStatus.COOKING),
			kitchen.orderNumbers(sessionId, SaleStatus.COMPLETED));
	}

	private String menuRedirect(Long campId) {
		return campId == null ? "redirect:/menus" : "redirect:/menus?campId=" + campId;
	}

	private Long selectedSessionId(HttpSession browserSession) {
		Object selected = browserSession.getAttribute("selectedSessionId");
		if (selected instanceof Long id) {
			try {
				var selectedBusinessSession = camps.session(id);
				if (selectedBusinessSession.started() && !selectedBusinessSession.closed())
					return id;
			}
			catch (IllegalArgumentException ignored) {
				// The selected camp or round may have been deleted.
			}
		}
		Long latest = camps.latestActiveSessionId();
		if (latest != null)
			browserSession.setAttribute("selectedSessionId", latest);
		else
			browserSession.removeAttribute("selectedSessionId");
		return latest;
	}

	@ExceptionHandler({ ArithmeticException.class, IllegalArgumentException.class })
	String invalid(Exception ex, RedirectAttributes flash, HttpServletRequest request) {
		flash.addFlashAttribute("message", "처리하지 못했습니다: " + ex.getMessage());
		if (request.getRequestURI().startsWith("/menus")) {
			String campId = request.getParameter("campId");
			if ("POST".equals(request.getMethod()) && campId != null && campId.matches("[0-9]{1,18}"))
				return "redirect:/menus?campId=" + campId;
			return "redirect:/menus";
		}
		if (request.getRequestURI().startsWith("/kitchen"))
			return "redirect:/kitchen";
		if (request.getRequestURI().startsWith("/camps"))
			return "redirect:/camps";
		return "redirect:/";
	}
}
