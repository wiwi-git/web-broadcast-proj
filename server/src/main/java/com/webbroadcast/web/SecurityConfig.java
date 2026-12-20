package com.webbroadcast.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

import com.webbroadcast.web.admin.ModerationController;
import com.webbroadcast.web.auth.AuthController;
import com.webbroadcast.web.broadcast.BroadcastController;
import com.webbroadcast.web.broadcast.MediaServerAuthController;
import com.webbroadcast.web.donation.CheckoutController;
import com.webbroadcast.web.donation.DonationController;
import com.webbroadcast.web.follow.FollowController;
import com.webbroadcast.web.simulcast.SimulcastController;
import com.webbroadcast.web.simulcast.SimulcastRelayController;

import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그인은 세션 쿠키로 유지한다 (ADR-0003). 시청과 목록 조회는 누구나 할 수 있고,
 * 상태를 바꾸는 요청은 로그인과 CSRF 토큰이 필요하다. Owner·Author 확인은 각 서비스가 한다.
 */
@Configuration
class SecurityConfig {

	static final String LOGOUT_PATH = "/api/auth/logout";

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
		provider.setPasswordEncoder(passwordEncoder);
		return new ProviderManager(provider);
	}

	/** 웹 요청을 받지 않는 변환 워커(ADR-0004)에서는 만들지 않는다. 비밀번호 인코더 등은 공통으로 쓴다. */
	@Bean
	@ConditionalOnWebApplication
	SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository securityContextRepository)
			throws Exception {
		http
			// 웹은 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 돌려보낸다. MediaMTX 인증 훅·중계 API와 결제 토큰 결제(ADR-0005)는
			// 쿠키로 인증하지 않으므로 CSRF 대상이 아니다
			// 시청 인원 하트비트는 로그인과 상관없이 기기 수만 세므로 CSRF 대상이 아니다
			.csrf(csrf -> csrf.spa().ignoringRequestMatchers(MediaServerAuthController.PATH,
					SimulcastRelayController.PATH + "/**", CheckoutController.CHECKOUT_PATH,
					BroadcastController.VIEWERS_PATH))
			.securityContext(context -> context.securityContextRepository(securityContextRepository))
			.authorizeHttpRequests(requests -> requests
				// 신고 처리와 회원 정지는 운영자만 한다
				.requestMatchers(ModerationController.PATH + "/**").hasRole("ADMIN")
				// 후원 내역은 본인 것만 보므로 조회도 로그인이 필요하다
				.requestMatchers(HttpMethod.GET, DonationController.DONATIONS_PATH).authenticated()
				.requestMatchers(HttpMethod.GET, FollowController.PATH).authenticated()
				.requestMatchers(HttpMethod.GET, "/api/videos/mine").authenticated()
				// YouTube Key는 본인 것만 다룬다
				.requestMatchers(SimulcastController.PATH, SimulcastController.PATH + "/**").authenticated()
				// 차단 목록도 본인 것만 본다 (BlockController)
				.requestMatchers("/api/blocks", "/api/blocks/**").authenticated()
				// 중계 비밀 값이 인증 수단이다. 컨트롤러가 확인한다 (ADR-0007)
				.requestMatchers(SimulcastRelayController.PATH + "/**").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/**", "/media/**").permitAll()
				.requestMatchers(HttpMethod.POST, AuthController.SIGN_UP_PATH, AuthController.LOGIN_PATH,
						MediaServerAuthController.PATH).permitAll()
				// 메일 속 링크로 하는 일(이메일 인증, 비밀번호 재설정)은 로그인하지 않아도 된다. CSRF 토큰은 필요하다
				.requestMatchers(HttpMethod.POST, AuthController.VERIFY_EMAIL_PATH,
						AuthController.PASSWORD_RESET_REQUEST_PATH, AuthController.PASSWORD_RESET_PATH).permitAll()
				// 결제 토큰이 인증 수단이다. 서비스가 토큰으로 Donation 하나만 찾아 처리한다
				.requestMatchers(CheckoutController.CHECKOUT_PATH).permitAll()
				// 시청 인원은 로그인하지 않은 시청자도 센다
				.requestMatchers(HttpMethod.POST, BroadcastController.VIEWERS_PATH).permitAll()
				.requestMatchers("/error", "/actuator/health/**").permitAll()
				// Prometheus는 로그인 없이 지표를 읽는다. 이 경로는 Caddy가 밖으로 넘기지 않는다
				.requestMatchers("/actuator/prometheus").permitAll()
				.anyRequest().authenticated())
			.exceptionHandling(exceptions -> exceptions
				.authenticationEntryPoint((request, response, e) ->
						writeProblem(response, HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."))
				// 로그인한 상태에서 거부되는 경우는 운영자 API이거나, CSRF 토큰이 없거나 맞지 않을 때다
				.accessDeniedHandler((request, response, e) -> writeProblem(response, HttpStatus.FORBIDDEN,
						request.getRequestURI().startsWith(ModerationController.PATH + "/") && !(e instanceof CsrfException)
								? "운영자만 할 수 있습니다."
								: "요청이 거부되었습니다. 페이지를 새로고침한 뒤 다시 시도해 주세요.")))
			.logout(logout -> logout
				.logoutUrl(LOGOUT_PATH)
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
			.requestCache(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable);
		return http.build();
	}

	/** ApiExceptionHandler와 같은 ProblemDetail 형식. detail은 고정 문구라 따로 이스케이프하지 않는다. */
	private static void writeProblem(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase()
				+ "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\"}");
	}
}
