package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.FinalPublishReserveRequest;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultTemplateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/** 최종 결과 예약 때 결과 확인 종료일이 불합격자 보관 기간(최종 공개 일시 + 3개월)을 넘지 않는지 확인한다 */
@ExtendWith(MockitoExtension.class)
class ResultPublishServiceTest {

    private static final LocalDateTime FINAL_PUBLISH_AT = LocalDateTime.now().plusDays(10);

    @Mock private CurrentRoundFinder currentRoundFinder;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private ResultRepository resultRepository;
    @Mock private ResultTemplateRepository resultTemplateRepository;

    @InjectMocks private ResultPublishService service;

    private Round round;

    @BeforeEach
    void setUp() {
        // 서류 마감은 4개월 전: 예전 기준(서류 마감일 + 3개월)이었다면 예약할 수 없는 회차
        LocalDateTime applyEndAt = LocalDateTime.now().minusMonths(4);
        round = Round.builder().applyStartAt(applyEndAt.minusDays(10)).applyEndAt(applyEndAt).build();
        round.reserveDocumentResult(LocalDateTime.now().minusDays(1));
        given(currentRoundFinder.find()).willReturn(round);
        given(resultTemplateRepository.existsByRoundAndType(any(), any())).willReturn(true);
    }

    @Test
    void 결과_확인_종료일이_최종_공개_일시_3개월_뒤까지면_예약된다() {
        LocalDateTime resultCheckEndAt = FINAL_PUBLISH_AT.plusMonths(3);

        service.reserveFinal(new FinalPublishReserveRequest(FINAL_PUBLISH_AT, resultCheckEndAt));

        assertThat(round.getResultPublication().getFinalPublishAt()).isEqualTo(FINAL_PUBLISH_AT);
        assertThat(round.getResultPublication().getResultCheckEndAt()).isEqualTo(resultCheckEndAt);
    }

    @Test
    void 결과_확인_종료일이_최종_공개_일시_3개월_뒤를_넘으면_예약할_수_없다() {
        LocalDateTime resultCheckEndAt = FINAL_PUBLISH_AT.plusMonths(3).plusMinutes(1);

        assertThatThrownBy(() -> service.reserveFinal(new FinalPublishReserveRequest(FINAL_PUBLISH_AT, resultCheckEndAt)))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.RECRUITMENT_INVALID_PUBLISH_SCHEDULE);
        assertThat(round.getResultPublication().getFinalPublishAt()).isNull();
    }
}
