package com.cleaner.be.auth;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import jakarta.servlet.http.HttpServletResponse;

/**
 * JWT 인증과 Kakao OAuth2 로그인 흐름을 Spring Security 필터 체인에 연결합니다.
 * 공개 인증 경로는 토큰 없이 허용하고, 나머지 API는 JWT 필터에서 인증된 요청만 통과시킵니다.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	/** CORS preflight와 URL별 인가 규칙, JWT 필터와 OAuth2 로그인을 하나의 보안 체인으로 구성합니다. */
	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter,
		KakaoOAuth2UserService kakaoOAuth2UserService, OAuth2LoginSuccessHandler oauth2LoginSuccessHandler,
		OAuth2LoginFailureHandler oauth2LoginFailureHandler) throws Exception {
		return http
			.csrf(csrf -> csrf.disable())
			// Spring Security가 CorsConfigurationSource 빈을 사용해 브라우저 preflight를 인증 필터 전에 처리합니다.
			.cors(Customizer.withDefaults())
			// OAuth2 state를 콜백까지 보관할 임시 세션만 허용하고 로그인 완료 시 핸들러가 폐기합니다.
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
			.authorizeHttpRequests(authorize -> authorize
				// 관리자 URL은 Controller 진입 전 JWT의 ROLE_ADMIN 권한을 검사합니다.
				.requestMatchers("/admin/**").hasRole("ADMIN")
				// CORS preflight와 인증·헬스체크·오류 경로는 JWT가 없어도 통과해야 브라우저 요청과 오류 응답을 정상 처리합니다.
				.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
				.requestMatchers(
					"/auth/**",
					"/api/auth/**",
					"/api/auth/signup",
					"/api/auth/login",
					"/api/auth/oauth/**",
					"/api/auth/refresh",
					"/api/auth/logout",
					"/oauth2/**",
					"/login/oauth2/**",
					"/error",
					"/health").permitAll()
				// 게시판 읽기만 공개하고, 같은 URL의 쓰기 요청은 아래 authenticated 규칙으로 로그인 검사를 거칩니다.
				.requestMatchers(HttpMethod.GET, "/api/boards", "/api/boards/*", "/api/services").permitAll()
				// 회원 탈퇴는 JWT가 생성한 인증 정보가 있어야만 현재 사용자의 계정을 삭제할 수 있습니다.
				.anyRequest().authenticated())
			.oauth2Login(oauth2 -> oauth2
				.userInfoEndpoint(userInfo -> userInfo.userService(kakaoOAuth2UserService))
				.successHandler(oauth2LoginSuccessHandler)
				.failureHandler(oauth2LoginFailureHandler))
			// 로그인하지 않은 요청과 권한 부족 요청을 각각 401·403으로 명확히 구분합니다.
			.exceptionHandling(exception -> exception
				.authenticationEntryPoint((request, response, authException) ->
					response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Authentication is required"))
				.accessDeniedHandler((request, response, accessDeniedException) ->
					response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access is denied")))
			// 기본 아이디/비밀번호 필터보다 먼저 JWT를 해석해야 인가 단계에서 회원 정보를 사용할 수 있습니다.
			.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
			.build();
	}

	/** 환경변수의 구체적인 프론트 출처만 허용해 쿠키 인증과 교차 출처 API 요청을 처리합니다. */
	@Bean
	CorsConfigurationSource corsConfigurationSource(
		@Value("${app.cors.allowed-origins:http://localhost:3000}") String allowedOrigins) {
		CorsConfiguration configuration = new CorsConfiguration();
		// 쉼표로 나뉜 출처를 공백 제거 후 구체적인 origin 목록으로만 등록합니다.
		List<String> origins = Arrays.stream(allowedOrigins.split(","))
			.map(String::trim).filter(origin -> !origin.isEmpty()).toList();
		configuration.setAllowedOrigins(origins);
		configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("*"));
		configuration.setAllowCredentials(true);
		configuration.setMaxAge(3600L);

		// 단일 CORS 설정을 모든 경로에 등록해 다른 MVC 설정과 중복되지 않게 합니다.
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}
}
