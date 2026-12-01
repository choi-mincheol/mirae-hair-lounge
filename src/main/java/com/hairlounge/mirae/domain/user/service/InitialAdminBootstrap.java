package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.security.PasswordPolicy;
import com.hairlounge.mirae.global.security.PasswordPolicyViolation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 초기 관리자 계정 부트스트랩 — 앱 기동 직후 1회 실행. (T01-07, F-AUTH-07, 설계: docs/02-architecture.md 4.6, ISMS A-11)
 *
 * <p><b>왜 필요한가</b>: 사용자 관리는 관리자만 할 수 있는데, 처음 설치하면 관리자가 없다. 그렇다고 코드·SQL 에
 * {@code admin/admin} 같은 기본 계정을 넣으면 누구나 아는 비밀번호가 된다(ISMS A-11 위반).
 * 그래서 설치한 사람이 저장소 밖 파일(~/.mirae/mirae.env)에 정한 값으로 <b>관리자가 없을 때만</b> 한 번 만든다.</p>
 *
 * <table>
 *   <caption>경우별 동작</caption>
 *   <tr><th>관리자 존재</th><th>환경변수</th><th>동작</th></tr>
 *   <tr><td>있음</td><td>없음</td><td>아무것도 하지 않음 (평상시)</td></tr>
 *   <tr><td>있음</td><td>있음</td><td>만들지 않음 + "mirae.env 에서 지우세요" 경고 (비밀번호가 파일에 남아 있음)</td></tr>
 *   <tr><td>없음</td><td>없음</td><td>만들지 않음 + 설정 방법 경고 (앱은 계속 기동)</td></tr>
 *   <tr><td>없음</td><td>올바름</td><td>관리자 생성 (BCrypt, 첫 로그인 때 비밀번호 변경 강제)</td></tr>
 *   <tr><td>없음</td><td>규칙 위반</td><td><b>기동 중단</b> — 약한 비밀번호로 관리자가 만들어지는 것을 막음</td></tr>
 * </table>
 *
 * <p>"관리자 존재"는 상태와 무관하게 센다(잠김·비활성 포함). 관리자 기록이 하나라도 있으면 환경변수로 관리자를 늘릴 수 없게 하기 위함이다.</p>
 *
 * <p><b>보안:</b> 비밀번호는 로그·예외 메시지에 절대 남기지 않는다. (ISMS L-4)</p>
 */
@Component
public class InitialAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialAdminBootstrap.class);

    /** 아이디 형식 — DB CHECK 제약(ck_app_user_login_id)과 같다 */
    static final Pattern LOGIN_ID_PATTERN = Pattern.compile("^[a-z0-9]{4,20}$");

    /** 이름 생략 시 기본값 */
    static final String DEFAULT_NAME = "관리자";

    /** 이름 최대 길이 — DB app_user.user_name VARCHAR(50) */
    static final int MAX_NAME_LENGTH = 50;

    private static final String ENV_GUIDE = "~/.mirae/mirae.env 에 MIRAE_INIT_ADMIN_LOGIN_ID 와 MIRAE_INIT_ADMIN_PASSWORD 를 넣고 다시 실행하세요. "
            + "(설명: docs/06-local-pc-operation.md 2.3)";

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final InitialAdminProperties properties;
    private final Clock clock;

    public InitialAdminBootstrap(UserMapper userMapper, PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                                 InitialAdminProperties properties, Clock clock) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.properties = properties;
        this.clock = clock;
    }

    /** 기동 직후 실행. 여기서 예외가 나면 앱 기동이 중단된다. */
    @Override
    public void run(ApplicationArguments args) {
        bootstrap();
    }

    /**
     * 필요하면 초기 관리자를 만든다.
     *
     * @return 이번에 관리자를 만들었으면 true
     * @throws IllegalStateException 관리자가 없는데 설정 값이 규칙에 맞지 않을 때 (→ 기동 중단)
     */
    boolean bootstrap() {
        long adminCount = userMapper.countByRole(UserRole.ADMIN);
        if (adminCount > 0) {
            if (properties.isConfigured()) {
                log.warn("관리자 계정이 이미 있어 초기 관리자 설정을 사용하지 않았습니다. "
                        + "보안을 위해 ~/.mirae/mirae.env 에서 MIRAE_INIT_ADMIN_LOGIN_ID·MIRAE_INIT_ADMIN_PASSWORD 줄을 지우세요.");
            }
            return false;
        }
        if (!properties.isConfigured()) {
            log.warn("관리자 계정이 없습니다. 사용자 관리 등 관리자 기능을 쓸 수 없습니다. " + ENV_GUIDE);
            return false;
        }

        String loginId = validateLoginId(properties.loginId());
        String password = validatePassword(properties.password(), loginId);
        String name = validateName(properties.name());

        OffsetDateTime now = OffsetDateTime.now(clock);
        try {
            userMapper.insert(new UserInsertParam(loginId, passwordEncoder.encode(password), name, UserRole.ADMIN,
                    true, now, null));
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("초기 관리자 아이디 '" + loginId + "' 는 이미 일반 사용자가 쓰고 있습니다. "
                    + "MIRAE_INIT_ADMIN_LOGIN_ID 를 다른 값으로 바꾸고 다시 실행하세요.", e);
        }
        log.info("초기 관리자 계정을 만들었습니다: loginId={}. 첫 로그인 때 비밀번호를 바꿔야 합니다. "
                + "보안을 위해 ~/.mirae/mirae.env 에서 MIRAE_INIT_ADMIN_PASSWORD 줄을 지우세요.", loginId);
        return true;
    }

    private static String validateLoginId(String value) {
        String loginId = value == null ? "" : value.trim();
        if (!LOGIN_ID_PATTERN.matcher(loginId).matches()) {
            throw new IllegalStateException("초기 관리자 아이디(MIRAE_INIT_ADMIN_LOGIN_ID)는 영문 소문자·숫자 4~20자여야 합니다. " + ENV_GUIDE);
        }
        return loginId;
    }

    /** 비밀번호 규칙 검사 — 위반 항목 안내만 하고 비밀번호 자체는 메시지에 넣지 않는다 */
    private String validatePassword(String password, String loginId) {
        List<PasswordPolicyViolation> violations = passwordPolicy.validate(password, loginId);
        if (!violations.isEmpty()) {
            String reasons = violations.stream().map(PasswordPolicyViolation::getMessage).collect(Collectors.joining(" / "));
            throw new IllegalStateException("초기 관리자 비밀번호(MIRAE_INIT_ADMIN_PASSWORD)가 비밀번호 규칙에 맞지 않습니다: "
                    + reasons + " — " + ENV_GUIDE);
        }
        return password;
    }

    private static String validateName(String value) {
        String name = InitialAdminProperties.hasText(value) ? value.trim() : DEFAULT_NAME;
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalStateException("초기 관리자 이름(MIRAE_INIT_ADMIN_NAME)은 " + MAX_NAME_LENGTH + "자 이하여야 합니다.");
        }
        return name;
    }
}
