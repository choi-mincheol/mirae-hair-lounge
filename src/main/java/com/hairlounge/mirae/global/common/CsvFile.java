package com.hairlounge.mirae.global.common;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/**
 * 내려받을 CSV 파일 (T09-04 공통) — 서비스가 만들고 컨트롤러가 {@link #toResponse()} 로 돌려준다.
 *
 * @param fileName 파일 이름 (한글 가능 — 응답 헤더에 RFC 5987 {@code filename*} 로 넣는다)
 * @param content  BOM 을 붙인 UTF-8 CSV ({@link com.hairlounge.mirae.global.util.CsvWriter#toBytes()})
 * @param rowCount 머리줄을 뺀 줄 수 (응답 헤더 {@code X-Row-Count} — 화면 안내용)
 */
public record CsvFile(String fileName, byte[] content, int rowCount) {

    /** 화면 JS 가 줄 수를 읽는 응답 헤더 */
    public static final String ROW_COUNT_HEADER = "X-Row-Count";

    /** 200 {@code text/csv; charset=UTF-8} + 첨부 파일 이름 + 저장 금지(브라우저·프록시 캐시에 남지 않게) */
    public ResponseEntity<byte[]> toResponse() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build());
        headers.setCacheControl(CacheControl.noStore());
        headers.set(ROW_COUNT_HEADER, String.valueOf(rowCount));
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(content);
    }

    /** byte[] 가 들어 있어 기본 toString 은 쓸모가 없다 — 이름·크기만 */
    @Override
    public String toString() {
        return "CsvFile[fileName=" + fileName + ", bytes=" + content.length + ", rowCount=" + rowCount + "]";
    }
}
