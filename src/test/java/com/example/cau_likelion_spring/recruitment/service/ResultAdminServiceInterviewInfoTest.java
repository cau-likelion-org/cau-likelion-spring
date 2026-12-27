package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.InterviewInfoResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ResultAdminServiceInterviewInfoTest {

    @Mock
    private CurrentRoundFinder currentRoundFinder;
    @Mock
    private ApplicationRepository applicationRepository;
    @Mock
    private ResultRepository resultRepository;
    @Mock
    private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    @Mock
    private ApplicantRepository applicantRepository;

    @InjectMocks
    private ResultAdminService service;

    @Test
    void 서류_합격자만_제출_일시_최신순으로_고른_면접_시간과_확정_일정을_함께_반환한다() {
        Round round = Round.builder().build();
        round.updateInterviewTimeSetting(LocalDate.of(2027, 3, 14), LocalDate.of(2027, 3, 15),
                LocalTime.of(10, 0), LocalTime.of(18, 0), 2);
        RoundPart backend = RoundPart.builder().round(round).part("백엔드").headCount(10).build();

        Applicant first = applicant(1L);
        Applicant second = applicant(2L);
        Applicant failed = applicant(3L);
        // 가입은 first가 먼저지만 제출은 first가 나중 → 제출 일시 최신순이면 first가 앞
        Application firstApp = application(10L, first, backend, LocalDateTime.of(2027, 3, 2, 12, 0));
        Application secondApp = application(20L, second, backend, LocalDateTime.of(2027, 3, 1, 12, 0));
        Application failedApp = application(30L, failed, backend, LocalDateTime.of(2027, 3, 3, 12, 0));

        Result secondResult = result(secondApp, ApplicationResult.PASS); // 일정 미입력
        Result firstResult = result(firstApp, ApplicationResult.PASS);
        firstResult.changeInterviewSchedule(LocalDateTime.of(2027, 3, 14, 10, 30), "310관 728호");
        Result failedResult = result(failedApp, ApplicationResult.FAIL);

        InterviewTime day2 = interviewTime(102L, round, LocalDateTime.of(2027, 3, 15, 12, 0));
        InterviewTime day1 = interviewTime(101L, round, LocalDateTime.of(2027, 3, 14, 10, 0));

        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of(firstApp, secondApp, failedApp));
        given(resultRepository.findAllByApplicationIn(any())).willReturn(List.of(secondResult, failedResult, firstResult));
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(first, second, failed));
        given(applicantInterviewTimeRepository.findAllByInterviewTime_Round(round)).willReturn(List.of(
                picked(first, day2), picked(first, day1), picked(failed, day1)));

        List<InterviewInfoResponse> response = service.getInterviewInfos(null);

        // 서류 불합격자 제외, 제출 일시 최신순
        assertThat(response).extracting(InterviewInfoResponse::applicationId).containsExactly(10L, 20L);

        InterviewInfoResponse firstInfo = response.get(0);
        assertThat(firstInfo.fixedInterviewDate()).isEqualTo(LocalDateTime.of(2027, 3, 14, 10, 30));
        assertThat(firstInfo.fixedInterviewSpot()).isEqualTo("310관 728호");
        assertThat(firstInfo.name()).isEqualTo("지원자1");
        assertThat(firstInfo.part()).isEqualTo("백엔드");
        // 지원자 상세와 같은 형태: 날짜 순으로 묶고, 칸 끝 시각 = 시작 + 2시간
        assertThat(firstInfo.interviewTimes()).extracting(InterviewTimesByDateResponse::getDate)
                .containsExactly(LocalDate.of(2027, 3, 14), LocalDate.of(2027, 3, 15));
        InterviewTimesByDateResponse.TimeSlot slot = firstInfo.interviewTimes().get(0).getTimes().get(0);
        assertThat(slot.getId()).isEqualTo(101L);
        assertThat(slot.getStartTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(slot.getEndTime()).isEqualTo(LocalTime.of(12, 0));

        // 일정 미입력·시간 미선택이면 null·빈 배열
        InterviewInfoResponse secondInfo = response.get(1);
        assertThat(secondInfo.fixedInterviewDate()).isNull();
        assertThat(secondInfo.fixedInterviewSpot()).isNull();
        assertThat(secondInfo.interviewTimes()).isEmpty();
    }

    @Test
    void roundId를_주면_그_회차를_조회한다() {
        Round pastRound = Round.builder().build();
        given(currentRoundFinder.findOrCurrent(5L)).willReturn(pastRound);
        given(applicationRepository.findAllByRoundPart_Round(pastRound)).willReturn(List.of());

        assertThat(service.getInterviewInfos(5L)).isEmpty();
        verify(currentRoundFinder, never()).find();
    }

    @Test
    void 제출된_지원서가_없으면_결과와_면접_시간을_조회하지_않는다() {
        Round round = Round.builder().build();
        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of());

        assertThat(service.getInterviewInfos(null)).isEmpty();
        verify(resultRepository, never()).findAllByApplicationIn(any());
        verify(applicantInterviewTimeRepository, never()).findAllByInterviewTime_Round(any());
    }

    private Applicant applicant(Long id) {
        Applicant applicant = Applicant.builder().name("지원자" + id).build();
        ReflectionTestUtils.setField(applicant, "id", id);
        return applicant;
    }

    private Application application(Long id, Applicant applicant, RoundPart roundPart, LocalDateTime submitAt) {
        Application application = Application.builder().applicant(applicant).roundPart(roundPart).submitAt(submitAt).build();
        ReflectionTestUtils.setField(application, "id", id);
        return application;
    }

    private Result result(Application application, ApplicationResult documentResult) {
        return Result.builder()
                .application(application).applicant(application.getApplicant())
                .documentResult(documentResult)
                .build();
    }

    private InterviewTime interviewTime(Long id, Round round, LocalDateTime at) {
        InterviewTime time = InterviewTime.builder().round(round).interviewDate(at).build();
        ReflectionTestUtils.setField(time, "id", id);
        return time;
    }

    private ApplicantInterviewTime picked(Applicant applicant, InterviewTime time) {
        return ApplicantInterviewTime.builder().applicant(applicant).interviewTime(time).build();
    }
}
