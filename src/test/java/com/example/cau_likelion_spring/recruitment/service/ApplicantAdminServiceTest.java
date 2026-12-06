package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantSubmitStatus;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantResultFilter;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSearchCondition;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ApplicantAdminServiceTest {

    /** 접수 마감 전인 회차 (미제출 = 작성 중) */
    private static final LocalDateTime DEADLINE = LocalDateTime.now().plusDays(1).withNano(0);

    private static final ApplicantSearchCondition NO_FILTER = new ApplicantSearchCondition(null, null, null, null);

    @Mock
    private ApplicantRepository applicantRepository;

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private ResultRepository resultRepository;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @InjectMocks
    private ApplicantAdminService service;

    @Test
    void 작성_중_정상_제출_지각_제출_지원자를_가입_순으로_결과와_함께_반환한다() {
        Round round = Round.builder().applyEndAt(DEADLINE).build();
        RoundPart backend = RoundPart.builder().round(round).part("백엔드").headCount(10).build();
        Applicant notSubmitted = applicant(1L, round, "작성중");
        Applicant onTime = applicant(2L, round, "정시");
        Applicant late = applicant(3L, round, "지각");
        Application onTimeApplication = application(20L, onTime, backend, DEADLINE);
        Application lateApplication = application(30L, late, backend, DEADLINE.plusMinutes(1));
        Result onTimeResult = Result.builder()
                .application(onTimeApplication).applicant(onTime)
                .documentResult(ApplicationResult.PASS).finalResult(ApplicationResult.HOLD)
                .build();

        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(notSubmitted, onTime, late));
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of(lateApplication, onTimeApplication));
        given(resultRepository.findAllByApplicationIn(any())).willReturn(List.of(onTimeResult));

        List<ApplicantSummaryResponse> response = service.getApplicants(NO_FILTER, null);

        assertThat(response).extracting(ApplicantSummaryResponse::name).containsExactly("작성중", "정시", "지각");
        assertThat(response).extracting(ApplicantSummaryResponse::submitStatus).containsExactly(
                ApplicantSubmitStatus.IN_PROGRESS, ApplicantSubmitStatus.SUBMITTED, ApplicantSubmitStatus.LATE_SUBMITTED);

        ApplicantSummaryResponse first = response.get(0);
        assertThat(first.applicationId()).isNull();
        assertThat(first.studentNumber()).isNull();
        assertThat(first.part()).isNull();
        assertThat(first.email()).isEqualTo("1@cau.ac.kr");
        assertThat(first.documentResult()).isNull();

        ApplicantSummaryResponse second = response.get(1);
        assertThat(second.applicationId()).isEqualTo(20L);
        assertThat(second.studentNumber()).isEqualTo("20240002");
        assertThat(second.part()).isEqualTo("백엔드");
        assertThat(second.documentResult()).isEqualTo(ApplicationResult.PASS);
        assertThat(second.finalResult()).isEqualTo(ApplicationResult.HOLD);

        assertThat(response.get(2).documentResult()).isNull();
    }

    @Test
    void roundId를_주면_그_회차의_지원자를_조회한다() {
        Round pastRound = Round.builder().applyEndAt(DEADLINE).build();
        ReflectionTestUtils.setField(pastRound, "id", 5L);
        given(currentRoundFinder.findOrCurrent(5L)).willReturn(pastRound);
        given(applicantRepository.findAllByRoundOrderByIdAsc(pastRound)).willReturn(List.of(applicant(1L, pastRound, "14기")));
        given(applicationRepository.findAllByRoundPart_Round(pastRound)).willReturn(List.of());

        assertThat(service.getApplicants(NO_FILTER, 5L)).extracting(ApplicantSummaryResponse::name).containsExactly("14기");
        verify(currentRoundFinder, never()).find();
    }

    @Test
    void 제출된_지원서가_없으면_결과를_조회하지_않는다() {
        Round round = Round.builder().applyEndAt(DEADLINE).build();
        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(applicant(1L, round, "가입만")));
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of());

        List<ApplicantSummaryResponse> response = service.getApplicants(NO_FILTER, null);

        assertThat(response).singleElement()
                .extracting(ApplicantSummaryResponse::submitStatus).isEqualTo(ApplicantSubmitStatus.IN_PROGRESS);
        verify(resultRepository, never()).findAllByApplicationIn(any());
    }

    @Test
    void 접수_마감이_지나도록_제출하지_않으면_미제출이다() {
        Round round = Round.builder().applyEndAt(LocalDateTime.now().minusMinutes(1)).build();
        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(applicant(1L, round, "미제출")));
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of());

        assertThat(service.getApplicants(NO_FILTER, null)).singleElement()
                .extracting(ApplicantSummaryResponse::submitStatus).isEqualTo(ApplicantSubmitStatus.NOT_SUBMITTED);
    }

    @Test
    void 필터_안의_값은_OR_필터끼리는_AND로_거른다() {
        givenThreeApplicants();

        // 제출 상태(정상 OR 지각) AND 결과(서류 합격 OR 최종 합격) → 서류 합격한 정시 제출자만
        ApplicantSearchCondition condition = new ApplicantSearchCondition(
                List.of(ApplicantSubmitStatus.SUBMITTED, ApplicantSubmitStatus.LATE_SUBMITTED),
                null, List.of(ApplicantResultFilter.DOCUMENT_PASS, ApplicantResultFilter.FINAL_PASS), null);

        assertThat(service.getApplicants(condition, null)).extracting(ApplicantSummaryResponse::name).containsExactly("정시");
    }

    @Test
    void 파트_id로_거르면_미제출_지원자는_빠진다() {
        givenThreeApplicants();

        ApplicantSearchCondition condition = new ApplicantSearchCondition(null, List.of(5L), null, null);

        assertThat(service.getApplicants(condition, null)).extracting(ApplicantSummaryResponse::name).containsExactly("정시", "지각");
    }

    @Test
    void 검색어는_이름_또는_학번에_포함되면_찾는다() {
        givenThreeApplicants();

        assertThat(service.getApplicants(keyword(" 작성 "), null)).extracting(ApplicantSummaryResponse::name).containsExactly("작성중");
        assertThat(service.getApplicants(keyword("20240003"), null)).extracting(ApplicantSummaryResponse::name).containsExactly("지각");
        assertThat(service.getApplicants(keyword("2024000"), null)).extracting(ApplicantSummaryResponse::name).containsExactly("정시", "지각");
    }

    @Test
    void 면접_보류는_최종_합격_탈락_어디에도_걸리지_않는다() {
        givenThreeApplicants(); // 정시: 서류 합격, 면접 보류

        ApplicantSearchCondition condition = new ApplicantSearchCondition(
                null, null, List.of(ApplicantResultFilter.FINAL_PASS, ApplicantResultFilter.FINAL_FAIL), null);

        assertThat(service.getApplicants(condition, null)).isEmpty();
    }

    private ApplicantSearchCondition keyword(String keyword) {
        return new ApplicantSearchCondition(null, null, null, keyword);
    }

    /** 작성중(미제출), 정시(파트 5, 서류 PASS·면접 HOLD), 지각(파트 5, 결과 없음) */
    private void givenThreeApplicants() {
        Round round = Round.builder().applyEndAt(DEADLINE).build();
        RoundPart backend = RoundPart.builder().round(round).part("백엔드").headCount(10).build();
        ReflectionTestUtils.setField(backend, "id", 5L);
        Applicant inProgress = applicant(1L, round, "작성중");
        Applicant onTime = applicant(2L, round, "정시");
        Applicant late = applicant(3L, round, "지각");
        Application onTimeApplication = application(20L, onTime, backend, DEADLINE);
        Application lateApplication = application(30L, late, backend, DEADLINE.plusMinutes(1));
        Result onTimeResult = Result.builder()
                .application(onTimeApplication).applicant(onTime)
                .documentResult(ApplicationResult.PASS).finalResult(ApplicationResult.HOLD)
                .build();

        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(inProgress, onTime, late));
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of(onTimeApplication, lateApplication));
        given(resultRepository.findAllByApplicationIn(any())).willReturn(List.of(onTimeResult));
    }

    private Applicant applicant(Long id, Round round, String name) {
        Applicant applicant = Applicant.builder()
                .round(round).name(name).phone("010-0000-000" + id).email(id + "@cau.ac.kr")
                .build();
        ReflectionTestUtils.setField(applicant, "id", id);
        return applicant;
    }

    private Application application(Long id, Applicant applicant, RoundPart roundPart, LocalDateTime submitAt) {
        Application application = Application.builder()
                .applicant(applicant).roundPart(roundPart)
                .studentNumber("2024000" + applicant.getId()).department("소프트웨어학부")
                .submitAt(submitAt)
                .build();
        ReflectionTestUtils.setField(application, "id", id);
        return application;
    }
}
