package com.example.cau_likelion_spring.notification.service;

import com.example.cau_likelion_spring.notification.repository.RecruitmentSubscriberRepository;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RecruitmentSubscriberServiceTest {

    private static final LocalDateTime FINAL_RESULT_AT = LocalDateTime.of(2026, 12, 5, 18, 0);

    @Mock
    private RecruitmentSubscriberRepository recruitmentSubscriberRepository;

    @Mock
    private RoundRepository roundRepository;

    @InjectMocks
    private RecruitmentSubscriberService service;

    @Test
    void 최종_결과_발표일이_지나면_그_전에_신청한_구독자를_삭제한다() {
        given(roundRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(roundWithFinalResultAt(FINAL_RESULT_AT)));
        given(recruitmentSubscriberRepository.deleteAllRegisteredBefore(FINAL_RESULT_AT)).willReturn(3);

        assertThat(service.resetAfterFinalResult(FINAL_RESULT_AT.plusHours(10))).isEqualTo(3);
        verify(recruitmentSubscriberRepository).deleteAllRegisteredBefore(FINAL_RESULT_AT);
    }

    @Test
    void 최종_결과_발표일_전이면_삭제하지_않는다() {
        given(roundRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(roundWithFinalResultAt(FINAL_RESULT_AT)));

        assertThat(service.resetAfterFinalResult(FINAL_RESULT_AT.minusMinutes(1))).isZero();
        verify(recruitmentSubscriberRepository, never()).deleteAllRegisteredBefore(any());
    }

    @Test
    void 모집공고에_최종_결과_발표일이_없으면_삭제하지_않는다() {
        given(roundRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(Round.builder().build()));

        assertThat(service.resetAfterFinalResult(FINAL_RESULT_AT)).isZero();
        verify(recruitmentSubscriberRepository, never()).deleteAllRegisteredBefore(any());
    }

    @Test
    void 회차가_없으면_삭제하지_않는다() {
        given(roundRepository.findTopByOrderByIdDesc()).willReturn(Optional.empty());

        assertThat(service.resetAfterFinalResult(FINAL_RESULT_AT)).isZero();
        verify(recruitmentSubscriberRepository, never()).deleteAllRegisteredBefore(any());
    }

    private Round roundWithFinalResultAt(LocalDateTime finalResultAt) {
        Round round = Round.builder().build();
        round.updateNoticeSchedule(null, null, null, null, null, finalResultAt, null);
        return round;
    }
}
