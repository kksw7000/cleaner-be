package com.cleaner.be.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 브라우저용 Google OAuth 설정 응답에 Client ID만 포함되는지 검증합니다. */
class GoogleOAuthConfigControllerTest {

	/** 설정된 Client ID를 반환하고 서버 시크릿이 응답에 없는지 확인합니다. */
	@Test
	void returnsPublicClientIdOnly() throws Exception {
		GoogleOAuthConfigController controller = new GoogleOAuthConfigController("public-client-id");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(get("/api/auth/oauth/google/client-id"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.clientId").value("public-client-id"))
			.andExpect(jsonPath("$.clientSecret").doesNotExist());
	}

	/** Client ID가 누락되면 Google 버튼 설정 실패를 명확한 503으로 반환합니다. */
	@Test
	void rejectsMissingClientId() throws Exception {
		GoogleOAuthConfigController controller = new GoogleOAuthConfigController("");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(get("/api/auth/oauth/google/client-id"))
			.andExpect(status().isServiceUnavailable());
	}
}
