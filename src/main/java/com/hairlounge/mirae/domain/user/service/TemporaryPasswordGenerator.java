package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.global.security.PasswordPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * 임시 비밀번호 생성기 — 사용자 등록·비밀번호 초기화 시 서버가 만든다. (T02-02 — F-USER-02·05)
 *
 * <ul>
 *   <li>암호학적 난수({@link SecureRandom}) 12자: 영문 대문자·소문자·숫자·특수문자를 각각 1자 이상 섞는다
 *       → 비밀번호 규칙(3종 8자 이상, ISMS A-2)을 항상 만족</li>
 *   <li>헷갈리기 쉬운 글자(0/O, 1/l/I)는 빼서 관리자가 직원에게 불러 줄 때 실수를 줄인다</li>
 *   <li>규칙 검사(아이디 포함·같은 문자 3연속)에 걸리면 다시 만든다</li>
 * </ul>
 *
 * <p>만든 비밀번호는 응답에 1회만 담고 로그·DB 에 평문으로 남기지 않는다. 대상은 첫 로그인 시 변경이 강제된다.</p>
 */
@Component
public class TemporaryPasswordGenerator {

    static final int LENGTH = 12;

    static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    static final String DIGITS = "23456789";
    static final String SPECIALS = "!@#$%^&*-_+=";
    private static final String ALL = UPPER + LOWER + DIGITS + SPECIALS;

    private final PasswordPolicy passwordPolicy;
    private final RandomGenerator random;

    /** 운영용 — 생성자가 둘이라 Spring 이 쓸 생성자를 지정한다 */
    @Autowired
    public TemporaryPasswordGenerator(PasswordPolicy passwordPolicy) {
        this(passwordPolicy, new SecureRandom());
    }

    /** 테스트용 — 난수 생성기 지정 */
    TemporaryPasswordGenerator(PasswordPolicy passwordPolicy, RandomGenerator random) {
        this.passwordPolicy = passwordPolicy;
        this.random = random;
    }

    /**
     * 임시 비밀번호를 만든다.
     *
     * @param loginId 대상 아이디 — 비밀번호에 아이디가 들어가지 않게 검사
     */
    public String generate(String loginId) {
        while (true) {
            List<Character> chars = new ArrayList<>(LENGTH);
            chars.add(pick(UPPER));
            chars.add(pick(LOWER));
            chars.add(pick(DIGITS));
            chars.add(pick(SPECIALS));
            while (chars.size() < LENGTH) {
                chars.add(pick(ALL));
            }
            Collections.shuffle(chars, random);
            StringBuilder sb = new StringBuilder(LENGTH);
            chars.forEach(sb::append);
            String candidate = sb.toString();
            if (passwordPolicy.isValid(candidate, loginId)) {
                return candidate;
            }
        }
    }

    private char pick(String source) {
        return source.charAt(random.nextInt(source.length()));
    }
}
