package com.example.cau_likelion_spring.global.config;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConcurrencyLimitedPasswordEncoderTest {

    @Test
    void BCrypt와_같은_결과를_낸다() {
        PasswordEncoder encoder = new ConcurrencyLimitedPasswordEncoder(new BCryptPasswordEncoder(), 2, Duration.ofSeconds(5));

        String encoded = encoder.encode("test1234");

        assertThat(encoder.matches("test1234", encoded)).isTrue();
        assertThat(encoder.matches("wrong", encoded)).isFalse();
        // 기존에 BCrypt로 저장된 비밀번호와도 호환
        assertThat(encoder.matches("test1234", new BCryptPasswordEncoder().encode("test1234"))).isTrue();
    }

    @Test
    void 동시에_정해진_개수까지만_계산한다() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        PasswordEncoder slow = new SlowEncoder(running, maxRunning, null);
        PasswordEncoder encoder = new ConcurrencyLimitedPasswordEncoder(slow, 2, Duration.ofSeconds(5));

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (int i = 0; i < 8; i++) {
                pool.submit(() -> encoder.matches("a", "b"));
            }
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(maxRunning.get()).isEqualTo(2);
    }

    @Test
    void 대기_한도를_넘기면_503을_던진다() throws Exception {
        CountDownLatch hold = new CountDownLatch(1);
        PasswordEncoder blocking = new SlowEncoder(new AtomicInteger(), new AtomicInteger(), hold);
        PasswordEncoder encoder = new ConcurrencyLimitedPasswordEncoder(blocking, 1, Duration.ofMillis(100));

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> first = pool.submit(() -> encoder.matches("a", "b"));   // 자리를 차지하고 대기
            Thread.sleep(50);

            assertThatThrownBy(() -> encoder.matches("a", "b"))
                    .isInstanceOf(CustomException.class)
                    .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_CHECK_BUSY);

            hold.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            hold.countDown();
            pool.shutdownNow();
        }
    }

    /** 동시에 몇 개가 계산 중인지 세는 느린 가짜 인코더 */
    private record SlowEncoder(AtomicInteger running, AtomicInteger maxRunning, CountDownLatch hold)
            implements PasswordEncoder {

        @Override
        public String encode(CharSequence rawPassword) {
            return rawPassword.toString();
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            int now = running.incrementAndGet();
            maxRunning.accumulateAndGet(now, Math::max);
            try {
                if (hold != null) {
                    hold.await(5, TimeUnit.SECONDS);
                } else {
                    Thread.sleep(100);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                running.decrementAndGet();
            }
            return true;
        }
    }
}
