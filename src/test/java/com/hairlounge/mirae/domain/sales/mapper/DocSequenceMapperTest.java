package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 문서번호 채번 SQL 테스트 (T06-01, 명세: docs/tables/doc_sequence.md).
 *
 * <p>공유 DB 라 날짜는 다른 테스트와 겹치지 않는 먼 미래의 무작위 날짜를 쓴다 (S-033).</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class DocSequenceMapperTest {

    @Autowired
    private DocSequenceMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("같은 날짜는 1, 2, 3 으로 이어지고 다른 날짜는 다시 1 부터 — 한 트랜잭션 연속 호출도 1차 캐시에 막히지 않는다 (S-043)")
    void numbersRestartEachDay() {
        LocalDate day = randomFarDate();
        LocalDate nextDay = day.plusDays(1);

        assertThat(mapper.next(DocSequenceType.SALES_ORDER, day)).isEqualTo(1);
        assertThat(mapper.next(DocSequenceType.SALES_ORDER, day)).isEqualTo(2);
        assertThat(mapper.next(DocSequenceType.SALES_ORDER, nextDay)).isEqualTo(1);
        assertThat(mapper.next(DocSequenceType.SALES_ORDER, day)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT last_value FROM doc_sequence WHERE seq_type = 'SALES_ORDER' AND seq_date = ?",
                Integer.class, day)).isEqualTo(3);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("동시에 200번 발급해도 번호가 겹치거나 빠지지 않는다 — 1 ~ 200 이 정확히 한 번씩 (8개 스레드, 호출마다 별도 트랜잭션)")
    void concurrentIssuesNeverCollide() throws Exception {
        LocalDate day = randomFarDate();
        int threads = 8;
        int perThread = 25;
        Set<Integer> issued = ConcurrentHashMap.newKeySet();
        List<Integer> all = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        int n = mapper.next(DocSequenceType.SALES_ORDER, day);
                        issued.add(n);
                        all.add(n);
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
            assertThat(all).hasSize(threads * perThread);
            assertThat(issued).containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, threads * perThread).boxed().toList());
        } finally {
            pool.shutdownNow();
            // 이 테스트는 트랜잭션 밖에서 커밋했으므로 직접 지운다 (앱 계정은 doc_sequence 삭제 가능)
            jdbc.update("DELETE FROM doc_sequence WHERE seq_type = 'SALES_ORDER' AND seq_date = ?", day);
        }
    }

    /** 다른 테스트·실제 판매일과 겹치지 않는 먼 미래 날짜 */
    private static LocalDate randomFarDate() {
        return LocalDate.of(2400, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(200_000));
    }
}
