package com.cleaner.be.admin;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.cleaner.be.auth.IssuedTokens;
import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.auth.RefreshTokenService;

/** 관리자 URL은 인증 유무와 USER 역할을 각각 401·403으로 구분하는지 확인합니다. */
@SpringBootTest
class AdminAuthorizationTest {

	private MockMvc mockMvc;

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private MemberRepository memberRepository;

	@Autowired
	private RefreshTokenService refreshTokenService;

	/** 실제 Spring Security 체인을 적용한 MockMvc를 준비해 URL 권한 규칙을 검증합니다. */
	@BeforeEach
	void setUp() {
		// 실제 SecurityFilterChain을 포함한 컨텍스트로 요청을 실행해 URL 권한 규칙을 검증합니다.
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
	}

	/** 공유 테스트 컨텍스트에 남은 회원 데이터가 다른 테스트에 영향을 주지 않도록 제거합니다. */
	@AfterEach
	void cleanUp() {
		// 공유 H2 컨텍스트를 사용하는 기존 인증 테스트와 회원 데이터가 충돌하지 않도록 정리합니다.
		memberRepository.deleteAll();
	}

	/** 인증된 일반 회원이 관리자 게시판에 접근하면 403으로 거부되는지 확인합니다. */
	@Test
	void userCannotAccessAdminBoards() throws Exception {
		Member user = memberRepository.save(new Member("user@example.com", "encoded-password", "user", "01012345678"));
		String accessToken = refreshTokenService.issueTokens(user).accessTokenResponse().accessToken();

		mockMvc.perform(get("/admin/boards").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
			.andExpect(status().isForbidden());
	}

	/** 인증 토큰이 없는 관리자 게시판 요청이 401로 거부되는지 확인합니다. */
	@Test
	void unauthenticatedUserCannotAccessAdminBoards() throws Exception {
		mockMvc.perform(get("/admin/boards"))
			.andExpect(status().isUnauthorized());
	}

	/** JWT 파싱에 실패한 Bearer 토큰은 예외 대신 401 인증 실패로 처리됩니다. */
	@Test
	void malformedAccessTokenReturnsUnauthorized() throws Exception {
		mockMvc.perform(get("/admin/boards")
				.header(HttpHeaders.AUTHORIZATION, "Bearer malformed-token"))
			.andExpect(status().isUnauthorized());
	}

	/** 로그아웃 처리로 폐기된 Access Token은 보호 API에서 401로 거부됩니다. */
	@Test
	void revokedAccessTokenCannotAccessProtectedApi() throws Exception {
		Member user = memberRepository.save(new Member("revoked-access@example.com", "encoded-password", "user", "01012345678"));
		IssuedTokens tokens = refreshTokenService.issueTokens(user);
		refreshTokenService.revoke(tokens.refreshToken());

		mockMvc.perform(get("/admin/boards")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessTokenResponse().accessToken()))
			.andExpect(status().isUnauthorized());
	}

	/** 일반 회원이 새 대시보드와 서비스 관리 API에 접근하면 모두 403으로 거부되는지 확인합니다. */
	@Test
	void userCannotAccessDashboardOrManageServices() throws Exception {
		Member user = memberRepository.save(new Member("regular@example.com", "encoded-password", "regular", "01012345678"));
		String accessToken = refreshTokenService.issueTokens(user).accessTokenResponse().accessToken();
		mockMvc.perform(get("/admin/dashboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
			.andExpect(status().isForbidden());
		mockMvc.perform(post("/admin/services").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"test\",\"category\":\"MATTRESS\",\"description\":\"test\",\"price\":1,\"imageId\":\"test\"}"))
			.andExpect(status().isForbidden());
	}

	/** 예약 API는 관리자 토큰을 받아도 일반 USER 역할이 아니면 403으로 거부합니다. */
	@Test
	void adminCannotCreateReservation() throws Exception {
		Member admin = memberRepository.save(new Member("admin-reservation@example.com", "encoded-password", "admin", "01055556666"));
		java.lang.reflect.Field role = Member.class.getDeclaredField("role");
		role.setAccessible(true);
		role.set(admin, com.cleaner.be.auth.Role.ADMIN);
		memberRepository.saveAndFlush(admin);
		String accessToken = refreshTokenService.issueTokens(admin).accessTokenResponse().accessToken();
		String date = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).plusDays(5).toString();
		mockMvc.perform(post("/api/reservations").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"serviceCategories\":[\"MATTRESS\"],\"scheduledAt\":\"" + date + "T10:00:00\",\"address\":\"서울시 중구 세종대로 110 101동 1001호\",\"contactName\":\"관리자\",\"contactPhone\":\"01055556666\",\"zonecode\":\"04524\",\"roadAddress\":\"서울시 중구 세종대로 110\",\"jibunAddress\":\"서울시 중구 태평로1가 31\",\"detailAddress\":\"101동 1001호\",\"parkingAvailable\":true}"))
			.andExpect(status().isForbidden());
	}

	/** ADMIN 전용 시간 잠금 API가 인증 전과 USER 역할에 대해 차단되는지 검증합니다. */
	@Test
	void reservationSlotLocksRequireAdminRole() throws Exception {
		mockMvc.perform(get("/admin/reservations/slots").param("year", "2026").param("month", "12"))
			.andExpect(status().isUnauthorized());
		Member user = memberRepository.save(new Member("slot-user-auth@example.com", "encoded-password", "user", "01077778888"));
		String accessToken = refreshTokenService.issueTokens(user).accessTokenResponse().accessToken();
		mockMvc.perform(post("/admin/reservations/slots").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"2026-12-20\",\"time\":\"10:00:00\"}"))
			.andExpect(status().isForbidden());
	}
}
