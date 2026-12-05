package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadRateLimiterTest {

    @Test
    void 한_번에_20회까지_허용하고_21번째는_429() {
        UploadRateLimiter limiter = new UploadRateLimiter(20, Duration.ofSeconds(30));

        for (int i = 0; i < 20; i++) {
            limiter.consume(1L);
        }

        assertThatThrownBy(() -> limiter.consume(1L))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_UPLOAD_TOO_MANY_REQUESTS);
    }

    @Test
    void 지원자마다_따로_센다() {
        UploadRateLimiter limiter = new UploadRateLimiter(2, Duration.ofSeconds(30));
        limiter.consume(1L);
        limiter.consume(1L);

        assertThatCode(() -> limiter.consume(2L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.consume(1L)).isInstanceOf(CustomException.class);
    }

    @Test
    void 시간이_지나면_다시_채워진다() throws InterruptedException {
        UploadRateLimiter limiter = new UploadRateLimiter(1, Duration.ofMillis(200));
        limiter.consume(1L);
        assertThatThrownBy(() -> limiter.consume(1L)).isInstanceOf(CustomException.class);

        Thread.sleep(300);

        assertThatCode(() -> limiter.consume(1L)).doesNotThrowAnyException();
    }

    @Test
    void 다_채워진_바구니는_정리해도_동작이_같다() {
        UploadRateLimiter limiter = new UploadRateLimiter(2, Duration.ofSeconds(30));
        limiter.consume(1L);
        limiter.consume(1L);

        limiter.removeFullBuckets();   // 다 쓴 바구니는 남아 있어야 함

        assertThatThrownBy(() -> limiter.consume(1L)).isInstanceOf(CustomException.class);
    }
}
