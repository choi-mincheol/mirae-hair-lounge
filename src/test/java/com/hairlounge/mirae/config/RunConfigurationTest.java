package com.hairlounge.mirae.config;

import com.hairlounge.mirae.MiraeApplication;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IntelliJ 공유 실행 구성({@code .run/MiraeApplication.run.xml}) 검사. (T11-03)
 *
 * <p>목적: 어느 PC(맥·윈도우)에서 저장소를 받아도 같은 실행 구성으로 바로 개발 서버를 띄우게 한다.
 * 저장소에 들어가는 파일이므로 다음을 빌드에서 지킨다.</p>
 * <ul>
 *   <li>실행 클래스가 실제 {@link MiraeApplication} 과 같다 (클래스 이동·이름 변경 시 함께 고치게)</li>
 *   <li>모듈 이름이 Gradle 프로젝트 이름({@code settings.gradle}) + {@code .main} 과 같다</li>
 *   <li><b>환경변수가 없다</b> — 비밀 값이 저장소에 들어가지 않게 (ISMS C-1, 개인 설정은 {@code ~/.mirae/mirae.env})</li>
 *   <li>운영 프로파일(prod)을 켜지 않는다 — 개발 실행은 기본 프로파일 local (AI·사람 모두 prod 기동은 지시가 있을 때만)</li>
 * </ul>
 */
class RunConfigurationTest {

    private static final Path RUN_CONFIG = Path.of(".run/MiraeApplication.run.xml");

    private static Element configuration;
    private static String raw;

    @BeforeAll
    static void load() throws Exception {
        assertThat(RUN_CONFIG).as("공유 실행 구성이 저장소에 있어야 한다").exists();
        raw = Files.readString(RUN_CONFIG);

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // 외부 엔티티를 읽지 않는다 (XXE 방지 — 테스트라도 습관적으로)
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document = factory.newDocumentBuilder().parse(RUN_CONFIG.toFile());
        NodeList configurations = document.getElementsByTagName("configuration");
        assertThat(configurations.getLength()).as("실행 구성은 하나").isEqualTo(1);
        configuration = (Element) configurations.item(0);
    }

    @Test
    @DisplayName("실행 클래스는 MiraeApplication, 모듈은 Gradle 프로젝트 이름 + .main, Community 에서도 되는 Application 형식")
    void runsMiraeApplication() throws Exception {
        assertThat(configuration.getAttribute("type")).isEqualTo("Application");
        assertThat(option("MAIN_CLASS_NAME")).isEqualTo(MiraeApplication.class.getName());

        String projectName = Files.readAllLines(Path.of("settings.gradle")).stream()
                .filter(line -> line.startsWith("rootProject.name"))
                .map(line -> line.replaceAll(".*'(.+)'.*", "$1"))
                .findFirst().orElseThrow();
        Element module = (Element) configuration.getElementsByTagName("module").item(0);
        assertThat(module.getAttribute("name")).isEqualTo(projectName + ".main");
    }

    @Test
    @DisplayName("환경변수·운영 프로파일이 없다 (비밀 값이 저장소에 들어가지 않게, 개발 실행은 기본 local)")
    void noSecretsAndNoProdProfile() {
        assertThat(configuration.getElementsByTagName("envs").getLength()).as("환경변수 목록 없음").isZero();
        assertThat(configuration.getElementsByTagName("env").getLength()).isZero();
        assertThat(raw).doesNotContain("MIRAE_", "PASSWORD", "SECRET", "profiles.active", "prod");
    }

    /** {@code <option name="..." value="..."/>} 값. 없으면 실패 */
    private static String option(String name) {
        NodeList options = configuration.getElementsByTagName("option");
        for (int i = 0; i < options.getLength(); i++) {
            Element option = (Element) options.item(i);
            if (name.equals(option.getAttribute("name"))) {
                return option.getAttribute("value");
            }
        }
        throw new AssertionError("실행 구성에 " + name + " 옵션이 없습니다");
    }
}
