package com.cleaner.be.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Refresh Token 세션의 발급, 원자적 회전, 재사용 감지 및 폐기를 처리합니다. */
@Service
public class RefreshTokenService {

	private final RefreshTokenSessionRepository sessionRepository;
	private final JwtTokenProvider tokenProvider;
	private final AuthService authService;

	public RefreshTokenService(RefreshTokenSessionRepository sessionRepository, JwtTokenProvider tokenProvider,
		AuthService authService) {
		this.sessionRepository = sessionRepository;
		this.tokenProvider = tokenProvider;
		this.authService = authService;
	}

	/** 로그인 세션을 저장한 뒤 첫 Access/Refresh Token 쌍을 발급합니다. */
	@Transactional
	public IssuedTokens issueTokens(Member member) {
		Instant now = Instant.now();
		sessionRepository.deleteExpiredBefore(now);
		UUID familyId = UUID.randomUUID();
		UUID tokenId = UUID.randomUUID();
		IssuedTokens tokens = tokenProvider.issueTokens(member, familyId, tokenId);
		sessionRepository.save(new RefreshTokenSession(familyId, member.getId(), hashRefreshToken(tokens.refreshToken()),
			now.plusSeconds(tokenProvider.getRefreshTokenValiditySeconds())));
		return tokens;
	}

	/**
	 * 세션 행 잠금 안에서 현재 토큰을 확인하고 한 번만 회전합니다.
	 * 이전 토큰 재사용은 세션을 폐기한 뒤 빈 결과로 반환해 폐기 트랜잭션이 커밋되게 합니다.
	 */
	@Transactional
	public Optional<IssuedTokens> rotate(String refreshToken) {
		Optional<RefreshTokenIdentity> identityResult = tokenProvider.getRefreshTokenIdentity(refreshToken);
		if (identityResult.isEmpty()) {
			return Optional.empty();
		}

		RefreshTokenIdentity identity = identityResult.get();
		Optional<RefreshTokenSession> sessionResult = sessionRepository.findByFamilyIdForUpdate(identity.familyId());
		if (sessionResult.isEmpty()) {
			return Optional.empty();
		}

		RefreshTokenSession session = sessionResult.get();
		Instant now = Instant.now();
		if (session.getRevokedAt() != null || !session.getExpiresAt().isAfter(now)) {
			return Optional.empty();
		}
		if (!session.getMemberId().equals(identity.memberId())) {
			// 서명된 토큰의 회원과 저장된 세션이 다르면 세션 식별 정보가 일치하지 않으므로 해당 세션을 폐기합니다.
			session.revoke(now);
			// 예외 대신 정상 결과로 반환해야 폐기 변경이 트랜잭션에 커밋됩니다.
			return Optional.empty();
		}
		if (!matchesCurrentToken(session, refreshToken)) {
			// 이미 회전된 토큰의 재사용은 탈취 가능성이 있으므로 같은 계열의 세션을 모두 폐기합니다.
			session.revoke(now);
			// 예외 대신 정상 결과로 반환해야 재사용 감지에 따른 폐기가 커밋됩니다.
			return Optional.empty();
		}

		Member member = authService.getMember(session.getMemberId());
		UUID nextTokenId = UUID.randomUUID();
		IssuedTokens nextTokens = tokenProvider.issueTokens(member, identity.familyId(), nextTokenId);
		session.rotate(hashRefreshToken(nextTokens.refreshToken()),
			now.plusSeconds(tokenProvider.getRefreshTokenValiditySeconds()));
		return Optional.of(nextTokens);
	}

	/** Access Token이 연결된 세션이 아직 활성 상태인지 확인해 로그아웃 후 토큰 사용을 차단합니다. */
	@Transactional(readOnly = true)
	public boolean isAccessTokenSessionActive(AccessTokenIdentity identity) {
		return sessionRepository.existsByFamilyIdAndMemberIdAndRevokedAtIsNullAndExpiresAtAfter(
			identity.familyId(), identity.memberId(), Instant.now());
	}

	/** 로그아웃 요청의 유효한 Refresh Token이 가리키는 세션을 폐기합니다. */
	@Transactional
	public void revoke(String refreshToken) {
		if (refreshToken == null) {
			return;
		}
		Optional<RefreshTokenIdentity> identityResult = tokenProvider.getRefreshTokenIdentity(refreshToken);
		if (identityResult.isEmpty()) {
			return;
		}
		sessionRepository.findByFamilyIdForUpdate(identityResult.get().familyId())
			.ifPresent(session -> session.revoke(Instant.now()));
	}

	/** 제공된 토큰의 SHA-256 해시만 현재 세션 해시와 비교해 원문을 DB에 보관하지 않습니다. */
	private boolean matchesCurrentToken(RefreshTokenSession session, String refreshToken) {
		byte[] storedHash = session.getCurrentTokenHash().getBytes(StandardCharsets.US_ASCII);
		byte[] presentedHash = hashRefreshToken(refreshToken).getBytes(StandardCharsets.US_ASCII);
		return MessageDigest.isEqual(storedHash, presentedHash);
	}

	/** 토큰 원문을 UTF-8 바이트로 해시해 고정 길이의 소문자 16진수 문자열로 저장합니다. */
	private String hashRefreshToken(String refreshToken) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(refreshToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is required for refresh token storage", exception);
		}
	}
}
