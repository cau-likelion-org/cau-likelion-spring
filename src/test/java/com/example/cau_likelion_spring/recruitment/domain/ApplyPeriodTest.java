package com.example.cau_likelion_spring.recruitment.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ApplyPeriodTest {

    private static final LocalDateTime END_AT = LocalDateTime.of(2026, 3, 9, 23, 59, 59);
    private final ApplyPeriod period = ApplyPeriod.of(END_AT.minusDays(7), END_AT);

    @Test
    void 마감_시각까지는_지각_제출_시간이_아니다() {
        assertThat(period.isInLateSubmitWindow(END_AT)).isFalse();
    }

    @Test
    void 마감_직후부터_1시간_정각까지는_지각_제출_시간이다() {
        assertThat(period.isInLateSubmitWindow(END_AT.plusSeconds(1))).isTrue();
        assertThat(period.isInLateSubmitWindow(END_AT.plusHours(1))).isTrue();
    }

    @Test
    void 마감_1시간이_지나면_지각_제출_시간이_아니다() {
        assertThat(period.isInLateSubmitWindow(END_AT.plusHours(1).plusSeconds(1))).isFalse();
    }

    @Test
    void 마감일이_비어_있으면_지각_제출_시간이_아니다() {
        assertThat(ApplyPeriod.empty().isInLateSubmitWindow(END_AT)).isFalse();
    }
}
