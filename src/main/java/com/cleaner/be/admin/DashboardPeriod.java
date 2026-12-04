package com.cleaner.be.admin;

/** 대시보드 기간과 시계열 집계 간격을 고정해 프런트 선택값과 서버 계산이 같은 기준을 사용합니다. */
public enum DashboardPeriod {
	WEEK("최근 1주"),
	MONTH("최근 1개월"),
	QUARTER("최근 1분기"),
	YEAR("최근 1년");

	private final String label;

	DashboardPeriod(String label) {
		this.label = label;
	}

	/** UI가 선택한 기간의 이름을 응답에 표시하도록 반환합니다. */
	public String label() { return label; }

}
