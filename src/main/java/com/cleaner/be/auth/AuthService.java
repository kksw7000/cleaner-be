package com.cleaner.be.auth;

import java.util.Locale;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.cleaner.be.auth.dto.SignupRequest;
import com.cleaner.be.auth.dto.SignupResponse;
import com.cleaner.be.auth.dto.LoginRequest;
import com.cleaner.be.auth.dto.LoginResponse;

/** 회원가입·로그인과 회원 상태 변경을 처리하며 인증 도메인의 저장 규칙을 관리합니다. */
@Service
public class AuthService {

	private final MemberRepository memberRepository;
	private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

	public AuthService(MemberRepository memberRepository) {
		this.memberRepository = memberRepository;
	}

	/**
	 * 회원가입의 핵심 처리입니다.
	 * 이메일을 표준화하고 중복을 확인한 다음, 원문 비밀번호 대신 BCrypt 해시를 저장합니다.
	 * 처리 중 예외가 발생하면 {@code @Transactional}에 의해 DB 저장은 롤백됩니다.
	 */
	@Transactional
	public SignupResponse signup(SignupRequest request) {
		// 대소문자와 앞뒤 공백 차이로 같은 이메일을 여러 번 가입하지 못하게 합니다.
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		if (memberRepository.findByEmail(email).isPresent()) {
			throw new DuplicateEmailException();
		}
		// 전화번호는 숫자만 남기고 나머지 문자는 제거합니다. (예: 010-1234-5678 → 01012345678)
		String phoneNumber = request.phoneNumber().replaceAll("[^0-9]", "");
		if (memberRepository.findByPhoneNumber(phoneNumber).isPresent()) {
			throw new DuplicatePhoneNumberException();
		}

		// 비밀번호 원문은 DB에 저장하지 않고 단방향 BCrypt 해시값만 저장합니다.
		Member member = memberRepository.save(new Member(
			email,
			passwordEncoder.encode(request.password()),
			request.name().trim(),
			phoneNumber
		));
		// 전화번호는 본인 마이페이지와 관리자 조회에서만 반환하므로 가입 응답에서 제외합니다.
		return new SignupResponse(member.getId(), member.getEmail(), member.getName());
	}

	/**
	 * 저장된 이메일과 BCrypt 비밀번호 해시를 이용해 로그인 정보를 검증합니다.
	 * 이메일이 없거나 비밀번호가 틀린 경우에는 같은 예외를 반환해 계정 유추를 막습니다.
	 */
	@Transactional(readOnly = true)
	public LoginResponse login(LoginRequest request) {
		// 회원가입 때와 같은 방식으로 이메일의 공백과 대소문자 차이를 제거합니다.
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		Member member = memberRepository.findByEmail(email)
			.orElseThrow(InvalidCredentialsException::new);

		// 평문끼리 비교하지 않고, 입력값을 저장된 BCrypt 해시와 안전하게 비교합니다.
		if (!passwordEncoder.matches(request.password(), member.getPassword())) {
			throw new InvalidCredentialsException();
		}
		validateNotSuspended(member);

		// 토큰 발급에는 회원 ID만 필요하므로 전화번호를 인증 결과에 포함하지 않습니다.
		return new LoginResponse(member.getId(), member.getEmail(), member.getName());
	}

	/**
	 * 로그인 또는 Refresh Token 갱신 과정에서 확인된 회원 ID로 회원 정보를 조회합니다.
	 * 토큰을 추출하거나 아이디를 찾는 메서드는 아니며, 존재하지 않는 회원이면 인증 실패로 처리합니다.
	 */
	@Transactional(readOnly = true)
	public Member getMember(Long memberId) {
		Member member = memberRepository.findById(memberId)
			.orElseThrow(InvalidCredentialsException::new);
		validateNotSuspended(member);
		return member;
	}

	/** 관리자 목록 화면이 회원 엔티티를 직접 조회하지 않도록 공통 회원 조회를 제공합니다. */
	@Transactional(readOnly = true)
	public Page<Member> getMembers(Pageable pageable) {
		return memberRepository.findAll(pageable);
	}

	/** 검색어가 있으면 이메일·이름·전화번호를 검색하고 없으면 전체 회원 페이지를 반환합니다. */
	@Transactional(readOnly = true)
	public Page<Member> getMembers(Pageable pageable, String keyword) {
		String term = keyword == null ? "" : keyword.trim();
		return term.isEmpty() ? memberRepository.findAll(pageable)
			: memberRepository.findByEmailContainingIgnoreCaseOrNameContainingIgnoreCaseOrPhoneNumberContaining(term, term, term, pageable);
	}

	/** 관리자 요청으로만 호출되며, 상태 변경 후 JWT 필터가 다음 요청부터 즉시 차단합니다. */
	@Transactional
	public Member updateMemberSuspension(Long memberId, boolean suspended) {
		Member member = memberRepository.findById(memberId)
			.orElseThrow(InvalidCredentialsException::new);
		member.updateSuspension(suspended);
		return member;
	}

	/**
	 * 인증된 사용자가 자신의 계정을 탈퇴할 때 호출됩니다.
	 * 회원을 즉시 삭제해 로그인과 새 토큰 발급을 차단하며, 삭제 대상이 없으면 인증 실패로 처리합니다.
	 */
	@Transactional
	public void withdraw(Long memberId) {
		Member member = memberRepository.findById(memberId)
			.orElseThrow(InvalidCredentialsException::new);
		memberRepository.delete(member);
	}

	/** 정지된 계정의 로그인과 토큰 갱신을 차단해 보호 API 접근이 이어지지 않게 합니다. */
	private void validateNotSuspended(Member member) {
		if (member.isSuspended()) {
			throw new SuspendedMemberException();
		}
	}
}
