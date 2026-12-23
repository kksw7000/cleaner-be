package com.cleaner.be.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 네이버 버튼 초기화에 필요한 공개 설정만 응답하고 시크릿을 숨기는지 검증합니다. */
class NaverOAuthConfigControllerTest {

	/** 설정된 Client ID와 콜백 주소를 반환하고 Client Secret은 포함하지 않습니다. */
	@Test
	void returnsPublicNaverConfigOnly() throws Exception {
		NaverOAuthConfigController controller = new NaverOAuthConfigController(
			"naver-client-id",
			"http://localhost:3000/auth/naver/callback");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(get("/api/auth/oauth/naver/config"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.clientId").value("naver-client-id"))
			.andExpect(jsonPath("$.redirectUri").value("http://localhost:3000/auth/naver/callback"))
			.andExpect(jsonPath("$.state").isNotEmpty())
			.andExpect(jsonPath("$.clientSecret").doesNotExist())
			.andExpect(cookie().exists("naver_oauth_state"))
			.andExpect(cookie().path("naver_oauth_state", "/api/auth"));
	}

	/** 필수 네이버 설정이 비어 있으면 로그인 시작 전에 명확한 503을 반환합니다. */
	@Test
	void rejectsMissingNaverConfig() throws Exception {
		NaverOAuthConfigController controller = new NaverOAuthConfigController("", "");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(get("/api/auth/oauth/naver/config"))
			.andExpect(status().isServiceUnavailable());
	}
}
