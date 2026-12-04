package com.cleaner.be.service;

/** 존재하지 않는 서비스 변경 요청을 공통 예외 처리기로 전달합니다. */
public class ServiceNotFoundException extends RuntimeException {
	public ServiceNotFoundException() {
		super("서비스를 찾을 수 없습니다.");
	}
}
