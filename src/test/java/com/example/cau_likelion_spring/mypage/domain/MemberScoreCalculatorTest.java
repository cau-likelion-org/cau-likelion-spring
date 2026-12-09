package com.example.cau_likelion_spring.mypage.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MemberScoreCalculatorTest {

    @Test
    void 과제_지각_감점이_섞여도_소수점_오차_없이_계산한다() {
        // 3.0 - 0.5(지각 1) - 2.0(결석 2) - 0.4(지각 제출 2) = 0.1 (반올림 전에는 0.09999999999999998)
        assertThat(MemberScoreCalculator.calculateTotal(1, 2, 0, 2, 0)).isEqualTo(0.1);
        // 3.0 - 0.6(지각 제출 3) = 2.4 (반올림 전에는 2.4000000000000004)
        assertThat(MemberScoreCalculator.calculateTotal(0, 0, 0, 3, 0)).isEqualTo(2.4);
    }

    @Test
    void 지각_제출_횟수별로_항상_소수_첫째_자리까지만_나온다() {
        for (int lateSubmit = 0; lateSubmit <= 15; lateSubmit++) {
            double total = MemberScoreCalculator.calculateTotal(0, 0, 0, lateSubmit, 0);
            assertThat(String.valueOf(total)).matches("\\d+\\.\\d");
        }
    }

    @Test
    void 감점이_기본_점수보다_크면_0점이다() {
        assertThat(MemberScoreCalculator.calculateTotal(0, 3, 1, 2, 0)).isEqualTo(0.0);
    }
}
