package com.cleaner.be.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import com.cleaner.be.auth.AuthService;
import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.Role;
import com.cleaner.be.board.BoardService;

/** 관리자 회원 응답이 가입 방식과 가입 시각을 안전하게 포함하는지 검증합니다. */
@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

	@Mock
	private BoardService boardService;

	@Mock
	private AuthService authService;

	@InjectMocks
	private AdminService adminService;

	/** 소셜 회원의 가입 정보를 엔티티에서 관리자 응답 DTO로 전달하는지 확인합니다. */
	@Test
	void includesSignupProviderAndCreatedAtInMemberResponse() {
		LocalDateTime createdAt = LocalDateTime.of(2026, 11, 30, 12, 0);
		Member member = mock(Member.class);
		when(member.getId()).thenReturn(7L);
		when(member.getEmail()).thenReturn("member@example.com");
		when(member.getName()).thenReturn("member");
		when(member.getPhoneNumber()).thenReturn("01012345678");
		when(member.getRole()).thenReturn(Role.USER);
		when(member.isSuspended()).thenReturn(false);
		when(member.getOauthProvider()).thenReturn("google");
		when(member.getCreatedAt()).thenReturn(createdAt);
		when(authService.getMembers(any(Pageable.class), isNull()))
			.thenReturn(new PageImpl<>(List.of(member)));

		var response = adminService.getMembers(0, 10, null);

		assertThat(response.content()).singleElement().satisfies(memberResponse -> {
			assertThat(memberResponse.oauthProvider()).isEqualTo("google");
			assertThat(memberResponse.createdAt()).isEqualTo(createdAt);
		});
	}
}
