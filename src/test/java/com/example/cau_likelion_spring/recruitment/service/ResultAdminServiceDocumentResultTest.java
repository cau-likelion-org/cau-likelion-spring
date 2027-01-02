package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.DocumentResultRequest;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

/** 서류 결과를 불합격으로 바꾸면 면접 결과·확정 면접 일정을 함께 비우는지, 최종 결과 예약 중에는 막는지 확인한다 */
@ExtendWith(MockitoExtension.class)
class ResultAdminServiceDocumentResultTest {

    private static final Long APPLICATION_ID = 10L;
    private static final LocalDateTime INTERVIEW_AT = LocalDateTime.of(2027, 3, 14, 10, 0);
    private static final String SPOT = "310관 B201";

    @Mock private CurrentRoundFinder currentRoundFinder;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private ResultRepository resultRepository;
    @Mock private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    @Mock private ApplicantRepository applicantRepository;

    @InjectMocks private ResultAdminService service;

    private final Application application = application();

    @Test
    void 합격에서_불합격으로_바꾸면_면접_결과와_확정_일정을_비운다() {
        Result result = givenSavedResult(documentPublishedRound(), ApplicationResult.PASS);

        service.updateDocumentResults(request(ApplicationResult.FAIL));

        assertThat(result.getDocumentResult()).isEqualTo(ApplicationResult.FAIL);
        assertThat(result.getFinalResult()).isNull();
        assertThat(result.getFixedInterviewDate()).isNull();
        assertThat(result.getFixedInterviewSpot()).isNull();
    }

    @Test
    void 불합격으로_바꿨다가_다시_합격으로_바꾸면_면접_정보를_새로_입력해야_한다() {
        Result result = givenSavedResult(documentPublishedRound(), ApplicationResult.PASS);

        service.updateDocumentResults(request(ApplicationResult.FAIL));
        service.updateDocumentResults(request(ApplicationResult.PASS));

        // 예전 일정이 남아 있지 않으므로, 지원자 결과 조회에서는 면접 정보가 저장될 때까지 서류 불합격으로 보인다
        assertThat(result.isDocumentPassed()).isTrue();
        assertThat(result.isInterviewScheduleEntered()).isFalse();
        assertThat(result.getFinalResult()).isNull();
    }

    @Test
    void 합격으로_다시_저장해도_면접_결과와_확정_일정은_그대로다() {
        Result result = givenSavedResult(documentPublishedRound(), ApplicationResult.PASS);

        service.updateDocumentResults(request(ApplicationResult.PASS));

        assertThat(result.getFinalResult()).isEqualTo(ApplicationResult.PASS);
        assertThat(result.getFixedInterviewDate()).isEqualTo(INTERVIEW_AT);
        assertThat(result.getFixedInterviewSpot()).isEqualTo(SPOT);
    }

    @Test
    void 최종_결과_공개_예약_중에는_서류_결과를_바꿀_수_없다() {
        Round round = documentPublishedRound();
        round.reserveFinalResult(LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(7));
        given(currentRoundFinder.find()).willReturn(round);

        assertThatThrownBy(() -> service.updateDocumentResults(request(ApplicationResult.FAIL)))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.RECRUITMENT_RESULT_LOCKED);
        verifyNoInteractions(applicationRepository, resultRepository);
    }

    @Test
    void 최종_결과가_공개된_뒤에는_서류_결과를_바꿀_수_있다() {
        Round round = documentPublishedRound();
        round.reserveFinalResult(LocalDateTime.now().minusHours(1), LocalDateTime.now().plusDays(7));
        Result result = givenSavedResult(round, ApplicationResult.PASS);

        service.updateDocumentResults(request(ApplicationResult.FAIL));

        assertThat(result.getDocumentResult()).isEqualTo(ApplicationResult.FAIL);
        assertThat(result.getFinalResult()).isNull();
    }

    /** 서류 결과만 공개된 회차 (공개 후에는 서류 결과를 다시 바꿀 수 있다) */
    private Round documentPublishedRound() {
        Round round = Round.builder().build();
        round.reserveDocumentResult(LocalDateTime.now().minusDays(2));
        return round;
    }

    /** 면접 결과·확정 일정까지 저장된 결과 */
    private Result givenSavedResult(Round round, ApplicationResult documentResult) {
        Result result = Result.builder()
                .application(application)
                .applicant(application.getApplicant())
                .documentResult(documentResult)
                .finalResult(ApplicationResult.PASS)
                .fixedInterviewDate(INTERVIEW_AT)
                .fixedInterviewSpot(SPOT)
                .build();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicationRepository.findAllByIdInAndRoundPart_Round(Set.of(APPLICATION_ID), round))
                .willReturn(List.of(application));
        given(resultRepository.findAllByApplicationIn(List.of(application))).willReturn(List.of(result));
        return result;
    }

    private static DocumentResultRequest request(ApplicationResult result) {
        return new DocumentResultRequest(List.of(APPLICATION_ID), result);
    }

    private static Application application() {
        Applicant applicant = Applicant.builder().name("지원자").build();
        Application application = Application.builder().applicant(applicant).build();
        ReflectionTestUtils.setField(application, "id", APPLICATION_ID);
        return application;
    }
}
