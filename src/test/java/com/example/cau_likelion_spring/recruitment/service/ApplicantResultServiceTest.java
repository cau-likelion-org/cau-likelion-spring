package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.ResultTemplateType;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantResultResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantResultResponse.Stage;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantResultResponse.Status;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultTemplateRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;

/** 서류 합격자라도 면접 정보(일시·장소)가 모두 저장되기 전에는 지원자에게 서류 불합격으로 보여주는지 확인한다 */
@ExtendWith(MockitoExtension.class)
class ApplicantResultServiceTest {

    private static final Long APPLICANT_ID = 1L;
    private static final LocalDateTime INTERVIEW_AT = LocalDateTime.of(2027, 3, 14, 10, 0);
    private static final String SPOT = "310관 B201";
    private static final String DOCUMENT_FAIL_TEXT = ResultTemplateType.DOCUMENT_FAIL.getDefaultText()
            .replace("{이름}", "지원자");

    @Mock private ApplicantRepository applicantRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private ResultRepository resultRepository;
    @Mock private ResultTemplateRepository resultTemplateRepository;
    @Mock private CurrentRoundFinder currentRoundFinder;
    @Spy private ResultMessageRenderer resultMessageRenderer = new ResultMessageRenderer();

    @InjectMocks private ApplicantResultService service;

    @Test
    void 면접_정보가_전혀_없으면_서류_결과는_서류_불합격으로_보인다() {
        givenDocumentPassed(null, null, documentPublishedRound());

        assertDocumentFail(service.getDocumentResult(APPLICANT_ID));
    }

    @Test
    void 일시만_있고_장소가_없으면_서류_불합격으로_보인다() {
        givenDocumentPassed(INTERVIEW_AT, null, documentPublishedRound());

        assertDocumentFail(service.getDocumentResult(APPLICANT_ID));
    }

    @Test
    void 장소만_있고_일시가_없으면_서류_불합격으로_보인다() {
        givenDocumentPassed(null, SPOT, documentPublishedRound());

        assertDocumentFail(service.getDocumentResult(APPLICANT_ID));
    }

    @Test
    void 면접_정보가_없으면_최종_결과_조회도_서류_불합격으로_보인다() {
        Result result = givenDocumentPassed(INTERVIEW_AT, null, finalPublishedRound());
        result.changeFinalResult(ApplicationResult.PASS);

        assertDocumentFail(service.getFinalResult(APPLICANT_ID));
    }

    @Test
    void 저장된_서류_결과는_합격_그대로다() {
        Result result = givenDocumentPassed(null, null, documentPublishedRound());

        service.getDocumentResult(APPLICANT_ID);

        assertThat(result.getDocumentResult()).isEqualTo(ApplicationResult.PASS);
        assertThat(result.isDocumentPassed()).isTrue();
    }

    @Test
    void 일시와_장소가_모두_있으면_면접_정보가_담긴_서류_합격_안내가_보인다() {
        givenDocumentPassed(INTERVIEW_AT, SPOT, documentPublishedRound());

        ApplicantResultResponse response = service.getDocumentResult(APPLICANT_ID);

        assertThat(response.getStage()).isEqualTo(Stage.DOCUMENT);
        assertThat(response.getStatus()).isEqualTo(Status.PASS);
        assertThat(response.getMessage()).contains(SPOT).doesNotContain("미정");
    }

    @Test
    void 면접_정보가_모두_있으면_최종_결과는_그대로_보인다() {
        Result result = givenDocumentPassed(INTERVIEW_AT, SPOT, finalPublishedRound());
        result.changeFinalResult(ApplicationResult.PASS);

        ApplicantResultResponse response = service.getFinalResult(APPLICANT_ID);

        assertThat(response.getStage()).isEqualTo(Stage.FINAL);
        assertThat(response.getStatus()).isEqualTo(Status.PASS);
    }

    @Test
    void 서류_결과_공개_전에는_면접_정보가_없어도_평가_중이다() {
        Round round = Round.builder().build();
        round.reserveDocumentResult(LocalDateTime.now().plusDays(1));
        givenDocumentPassed(null, null, round);

        ApplicantResultResponse response = service.getDocumentResult(APPLICANT_ID);

        assertThat(response.getStatus()).isEqualTo(Status.EVALUATING);
    }

    private void assertDocumentFail(ApplicantResultResponse response) {
        assertThat(response.getStage()).isEqualTo(Stage.DOCUMENT);
        assertThat(response.getStatus()).isEqualTo(Status.FAIL);
        assertThat(response.getMessage()).isEqualTo(DOCUMENT_FAIL_TEXT);
    }

    /** 서류 결과만 공개된 회차 */
    private Round documentPublishedRound() {
        Round round = Round.builder().build();
        round.reserveDocumentResult(LocalDateTime.now().minusDays(2));
        return round;
    }

    /** 서류·최종 결과가 모두 공개되고 결과 확인 기간 중인 회차 */
    private Round finalPublishedRound() {
        Round round = documentPublishedRound();
        round.reserveFinalResult(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(7));
        return round;
    }

    /** 서류 합격으로 저장된 지원자 (면접 정보는 인자로 받은 값) */
    private Result givenDocumentPassed(LocalDateTime interviewAt, String spot, Round round) {
        Applicant applicant = Applicant.builder().round(round).name("지원자").build();
        Application application = Application.builder().applicant(applicant).build();
        Result result = Result.builder()
                .application(application)
                .applicant(applicant)
                .documentResult(ApplicationResult.PASS)
                .fixedInterviewDate(interviewAt)
                .fixedInterviewSpot(spot)
                .build();

        given(applicantRepository.findById(APPLICANT_ID)).willReturn(Optional.of(applicant));
        given(currentRoundFinder.find()).willReturn(round);
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round))
                .willReturn(Optional.of(application));
        given(resultRepository.findByApplication(application)).willReturn(Optional.of(result));
        lenient().when(resultTemplateRepository.findByRoundAndType(any(), any())).thenReturn(Optional.empty());
        return result;
    }
}
