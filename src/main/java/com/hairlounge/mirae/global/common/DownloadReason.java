package com.hairlounge.mirae.global.common;

/**
 * 다운로드 사유 — T09-04 (ISMS P-3 "다운로드 시 사유·일시 감사 로그", 2026-12-11 사용자 결정 3).
 * 고르기만 하면 되도록 자주 쓰는 사유를 두고, 그 밖은 {@link #OTHER} + 직접 입력.
 */
public enum DownloadReason {
    TAX_REPORT("세무 신고"),
    BOOKKEEPING("장부 정리·분석"),
    BACKUP("백업"),
    OTHER("기타");

    private final String label;

    DownloadReason(String label) {
        this.label = label;
    }

    /** 화면·감사 로그에 쓰는 한글 이름 */
    public String label() {
        return label;
    }
}
