package com.hairlounge.mirae.support.db;

import org.springframework.test.context.ContextConfiguration;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * DB 가 필요한 테스트에 붙이는 애너테이션. 테스트용 embedded PostgreSQL 18 에 접속하게 한다. (T00-04)
 *
 * <p>사용 예</p>
 * <pre>{@code
 * @SpringBootTest
 * @UseEmbeddedPostgres
 * class SomeIntegrationTest { ... }
 *
 * @MybatisTest
 * @AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE) // H2 등으로 바꿔치기 금지
 * @UseEmbeddedPostgres
 * class ProductMapperTest { ... }
 * }</pre>
 *
 * <p>{@code @WebMvcTest} 처럼 DB 를 쓰지 않는 테스트에는 붙이지 않는다. (불필요한 DB 기동 방지)</p>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@ContextConfiguration(initializers = EmbeddedPostgresInitializer.class)
public @interface UseEmbeddedPostgres {
}
