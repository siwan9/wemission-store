package com.wemission.campstore.security;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class StaffPinController {
	private final StaffPinService staffPinService;

	public StaffPinController(StaffPinService staffPinService) {
		this.staffPinService = staffPinService;
	}

	@PostMapping("/camps/staff-pin")
	String changeStaffPin(@RequestParam String currentPin, @RequestParam String newPin,
		@RequestParam String confirmPin, RedirectAttributes flash) {
		staffPinService.change(currentPin, newPin, confirmPin);
		flash.addFlashAttribute("message", "진입 PIN을 변경했습니다.");
		return "redirect:/camps#staff-pin";
	}
}
