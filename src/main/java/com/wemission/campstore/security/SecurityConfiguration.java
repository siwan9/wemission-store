package com.wemission.campstore.security;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfiguration {
	// TODO : AuthenticationManager 커스텀 말고 이렇게 하는게 더 나을까? 여기서 db 호출이 옳은 구조인가?
	@Bean
	UserDetailsService users(JdbcTemplate jdbcTemplate) {
		return username -> {
			var credentials = jdbcTemplate.query(
				"select password_hash from staff_credential where username = ?",
				(resultSet, rowNumber) -> resultSet.getString("password_hash"), username);
			if (credentials.isEmpty())
				throw new UsernameNotFoundException("Staff account not found");

			return User.withUsername(username).password(credentials.get(0)).roles("STAFF").build();
		};
	}

	@Bean
	PasswordEncoder encoder() {
		// 해시 저장 시 키 값의 접두사를 보고 인코딩, 디코딩 방식 결정
		// argon2 : 새 pin 저장 시 쓸 알고리즘
		var encoders = Map.<String, PasswordEncoder>of(
			"argon2", Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8(),
			"bcrypt", new BCryptPasswordEncoder());
		var encoder = new DelegatingPasswordEncoder("argon2", encoders);
		// 접두사가 없다면 기본으로 사용할 인코딩 방식 지정
		encoder.setDefaultPasswordEncoderForMatches(new BCryptPasswordEncoder());
		return encoder;
	}

	@Bean
	UserDetailsPasswordService userDetailsPasswordService(JdbcTemplate jdbcTemplate) {
		// 인증 성공 후 메서드는 비밀번호 업데이트 여부를 확인 후 반영하도록 동작한다.
		// 업데이트 동작은 해당 메서드를 실행하여 동작한다.
		// DelegatingPasswordEncoder는 기본 인코딩 방식과 기존 비밀번호 해시가 일치하지 않으면, 업데이트 하도록 메서드가 구현되어있다.
		return (user, newPassword) -> {
			jdbcTemplate.update(
				"update staff_credential set password_hash = ? where username = ?",
				newPassword, user.getUsername());
			return User.withUserDetails(user).password(newPassword).build();
		};
	}

	@Bean
	DaoAuthenticationProvider daoAuthenticationProvider(
		UserDetailsService users,
		PasswordEncoder encoder,
		UserDetailsPasswordService passwordService) {
		var provider = new DaoAuthenticationProvider(users);
		provider.setPasswordEncoder(encoder);
		provider.setUserDetailsPasswordService(passwordService);
		return provider;
	}

	@Bean
	ApplicationRunner initializeStaffPin(
		JdbcTemplate jdbcTemplate,
		PasswordEncoder passwordEncoder,
		@Value("${STORE_PIN:}") String initialPin) {
		return args -> {
			Integer count = jdbcTemplate.queryForObject(
				"select count(*) from staff_credential where username = ?", Integer.class, "staff");
			if (count != null && count > 0)
				return;

			if (!initialPin.matches("[0-9]{6,12}"))
				throw new IllegalStateException(
					"Set STORE_PIN to a 6-12 digit PIN for the first startup; it is stored as an Argon2id hash.");

			jdbcTemplate.update(
				"insert into staff_credential (username, password_hash) values (?, ?)",
				"staff", passwordEncoder.encode(initialPin));
		};
	}

	// AuthenticationManger -> AuthenticationProvider(Dao) -> UserDetailsService -> UserDetails를 DB에서 상세 조회 및 비교
	@Bean
	SecurityFilterChain chain(HttpSecurity http, DaoAuthenticationProvider authenticationProvider) throws Exception {
		return http.authorizeHttpRequests(a -> a.requestMatchers("/login", "/style.css", "/actuator/health", "/error")
				.permitAll()
				.anyRequest()
				.authenticated())
			.authenticationProvider(authenticationProvider)
			.formLogin(f -> f.loginPage("/login").defaultSuccessUrl("/workspace", true).permitAll())
			.headers(h -> h.frameOptions(frame -> frame.sameOrigin()))
			.logout(l -> l.logoutSuccessUrl("/login")).build();
	}
}
