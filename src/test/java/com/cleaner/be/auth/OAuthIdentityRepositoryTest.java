package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/** 제공자 ID UNIQUE 제약이 동일 외부 계정의 중복 연결을 DB에서 차단하는지 확인합니다. */
@SpringBootTest
@Transactional
class OAuthIdentityRepositoryTest {

	@Autowired
	private MemberRepository memberRepository;

	@Autowired
	private OAuthIdentityRepository oauthIdentityRepository;

	/** 동일 provider와 provider ID를 두 회원에 연결하려는 저장을 거부합니다. */
	@Test
	void providerAndProviderUserIdMustBeUnique() {
		Member firstMember = memberRepository.saveAndFlush(
			new Member("first@example.com", null, "첫 회원", null));
		Member secondMember = memberRepository.saveAndFlush(
			new Member("second@example.com", null, "두 번째 회원", null));
		oauthIdentityRepository.saveAndFlush(new OAuthIdentity(firstMember, "google", "google-sub-unique"));

		assertThatThrownBy(() -> oauthIdentityRepository.saveAndFlush(
			new OAuthIdentity(secondMember, "google", "google-sub-unique")))
			.isInstanceOf(DataIntegrityViolationException.class);
	}
}
