package com.wemission.campstore.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffPinService {
	private final JdbcTemplate jdbc;
	private final PasswordEncoder passwordEncoder;

	public StaffPinService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
		this.jdbc = jdbc;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public void change(String currentPin, String newPin, String confirmation) {
		if (newPin == null || !newPin.matches("[0-9]{6,12}"))
			throw new IllegalArgumentException("새 PIN은 숫자 6~12자리로 입력해주세요.");
		if (!newPin.equals(confirmation))
			throw new IllegalArgumentException("새 PIN 확인이 일치하지 않습니다.");
		String existing = jdbc.query("select password_hash from staff_credential where username = ? for update",
			(rs, row) -> rs.getString("password_hash"), "staff").stream().findFirst()
			.orElseThrow(() -> new IllegalStateException("직원 PIN 정보를 찾을 수 없습니다."));
		if (currentPin == null || !passwordEncoder.matches(currentPin, existing))
			throw new IllegalArgumentException("현재 PIN이 올바르지 않습니다.");
		jdbc.update("update staff_credential set password_hash = ? where username = ?",
			passwordEncoder.encode(newPin), "staff");
	}
}
