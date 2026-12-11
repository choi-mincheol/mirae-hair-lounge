package com.hairlounge.mirae.global.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link CsvWriter} 테스트 — BOM·RFC 4180 따옴표·수식 주입 방지·숫자·빈칸. (T09-04)
 */
class CsvWriterTest {

    @Test
    @DisplayName("파일은 UTF-8 BOM(EF BB BF)으로 시작하고, 줄 끝은 CRLF, 한글은 UTF-8 그대로")
    void bomAndLineEnd() {
        byte[] bytes = CsvWriter.withHeader(List.of("상호", "합계")).row(List.of("헤어살롱 봄", 11000)).toBytes();

        assertThat(Arrays.copyOf(bytes, 3)).containsExactly((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        assertThat(new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8)).isEqualTo("상호,합계\r\n헤어살롱 봄,11000\r\n");
    }

    @Test
    @DisplayName("쉼표·큰따옴표·줄바꿈이 있는 칸은 큰따옴표로 감싸고, 안의 큰따옴표는 두 번 쓴다")
    void quoting() {
        assertThat(CsvWriter.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvWriter.cell("그 \"봄\" 미용실")).isEqualTo("\"그 \"\"봄\"\" 미용실\"");
        assertThat(CsvWriter.cell("첫 줄\n둘째 줄")).isEqualTo("\"첫 줄\n둘째 줄\"");
        assertThat(CsvWriter.cell("평범한 글자")).isEqualTo("평범한 글자");
    }

    @Test
    @DisplayName("수식 주입 방지: 글자 칸이 = + - @ 탭 CR 로 시작하면 앞에 ' 를 붙인다 (감싸기가 필요하면 그 뒤에 감싼다)")
    void formulaInjection() {
        assertThat(CsvWriter.cell("=SUM(A1:A9)")).isEqualTo("'=SUM(A1:A9)");
        assertThat(CsvWriter.cell("+82-10-1234")).isEqualTo("'+82-10-1234");
        assertThat(CsvWriter.cell("-1")).isEqualTo("'-1");
        assertThat(CsvWriter.cell("@cmd")).isEqualTo("'@cmd");
        assertThat(CsvWriter.cell("\tTAB")).isEqualTo("'\tTAB");
        assertThat(CsvWriter.cell("\r=1")).isEqualTo("\"'\r=1\"");
        assertThat(CsvWriter.cell("=HYPERLINK(\"http://x\",\"y\")")).isEqualTo("\"'=HYPERLINK(\"\"http://x\"\",\"\"y\"\")\"");
        // 가운데에 있는 기호는 그대로
        assertThat(CsvWriter.cell("A=B")).isEqualTo("A=B");
        assertThat(CsvWriter.cell("2026-12-11")).isEqualTo("2026-12-11");
    }

    @Test
    @DisplayName("숫자 칸은 그대로(음수도 숫자 — 엑셀 합계 가능), BigDecimal 은 지수 표기 없이, null 은 빈칸")
    void numbersAndNull() {
        assertThat(CsvWriter.cell(-5)).isEqualTo("-5");
        assertThat(CsvWriter.cell(new BigDecimal("1E+3"))).isEqualTo("1000");
        assertThat(CsvWriter.cell(new BigDecimal("12000"))).isEqualTo("12000");
        assertThat(CsvWriter.cell(7L)).isEqualTo("7");
        assertThat(CsvWriter.cell(null)).isEmpty();
        assertThat(CsvWriter.cell("")).isEmpty();
    }

    @Test
    @DisplayName("줄 수는 머리줄 제외, 칸 수가 머리줄과 다르면 거부, 머리줄 없음 거부")
    void rowCountAndColumns() {
        CsvWriter csv = CsvWriter.withHeader(List.of("a", "b"));
        assertThat(csv.rowCount()).isZero();
        csv.row(Arrays.asList("1", null)).row(List.of("2", "3"));
        assertThat(csv.rowCount()).isEqualTo(2);
        assertThat(new String(csv.toBytes(), StandardCharsets.UTF_8)).endsWith("a,b\r\n1,\r\n2,3\r\n");

        assertThatThrownBy(() -> csv.row(List.of("only one"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CsvWriter.withHeader(List.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
