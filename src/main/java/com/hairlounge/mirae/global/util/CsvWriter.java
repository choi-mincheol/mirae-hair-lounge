package com.hairlounge.mirae.global.util;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * CSV 파일 만들기 — T09-04 다운로드 공통 부품 (설계: docs/menus/M09-system.md 1.2, ISMS P-3).
 *
 * <p>규칙</p>
 * <ul>
 *   <li><b>UTF-8 + BOM</b> — 엑셀이 한글을 깨지 않고 연다. 줄 끝은 {@code \r\n} (RFC 4180)</li>
 *   <li>쉼표·큰따옴표·줄바꿈이 있는 칸은 큰따옴표로 감싸고, 안의 큰따옴표는 두 번 쓴다</li>
 *   <li><b>수식 주입 방지 (CSV Injection)</b> — 글자 칸이 {@code = + - @}·탭·CR 로 시작하면 앞에 {@code '} 를 붙여
 *       엑셀이 수식으로 실행하지 않게 한다 (상호·메모 등 사용자가 넣은 글자가 그대로 들어가므로)</li>
 *   <li>숫자 칸({@link Number})은 그대로 — 음수도 숫자라 엑셀에서 합계를 낼 수 있다. {@link BigDecimal} 은 지수 표기 없이</li>
 *   <li>{@code null} 은 빈칸</li>
 * </ul>
 *
 * <p>사용: {@code CsvWriter.withHeader(List.of("판매일", "합계")).row(List.of(date, amount)).toBytes()}.
 * 날짜·상태 같은 표시 형식은 부르는 쪽이 글자로 바꿔 넘긴다.</p>
 */
public final class CsvWriter {

    /** UTF-8 BOM (EF BB BF) */
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final String LINE_END = "\r\n";

    private final StringBuilder body = new StringBuilder();
    private final int columns;
    private int rows;

    private CsvWriter(List<String> header) {
        this.columns = header.size();
        appendLine(header);
    }

    /** 머리줄로 시작한다 */
    public static CsvWriter withHeader(List<String> header) {
        if (header == null || header.isEmpty()) {
            throw new IllegalArgumentException("CSV 머리줄이 비었습니다.");
        }
        return new CsvWriter(header);
    }

    /**
     * 한 줄 추가. 칸 수가 머리줄과 다르면 {@link IllegalArgumentException} (열이 밀린 파일을 만들지 않게).
     * {@code List.of} 는 null 을 못 넣으므로 null 칸이 있으면 {@link java.util.Arrays#asList} 로 넘긴다.
     */
    public CsvWriter row(List<?> values) {
        if (values.size() != columns) {
            throw new IllegalArgumentException("CSV 칸 수가 머리줄(" + columns + ")과 다릅니다: " + values.size());
        }
        appendLine(values);
        rows++;
        return this;
    }

    /** 머리줄을 뺀 줄 수 */
    public int rowCount() {
        return rows;
    }

    /** BOM 을 붙인 UTF-8 바이트 */
    public byte[] toBytes() {
        byte[] text = body.toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream(BOM.length + text.length);
        out.writeBytes(BOM);
        out.writeBytes(text);
        return out.toByteArray();
    }

    private void appendLine(List<?> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                body.append(',');
            }
            body.append(cell(values.get(i)));
        }
        body.append(LINE_END);
    }

    /** 한 칸의 CSV 표기 */
    static String cell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        if (value instanceof Number number) {
            return number.toString();
        }
        String text = value.toString();
        if (!text.isEmpty() && isFormulaStart(text.charAt(0))) {
            text = "'" + text;
        }
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    /** 엑셀이 수식으로 해석하는 첫 글자 (OWASP CSV Injection) */
    private static boolean isFormulaStart(char c) {
        return c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r';
    }
}
