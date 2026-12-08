package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleRequest;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleResponse.WarningType;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/** 확정 면접 일정 경고: 지원자가 고른 칸(시작~시작 + slotHours) 기준으로 가능 시간 밖인지 판정한다 */
@ExtendWith(MockitoExtension.class)
class ResultAdminServiceScheduleWarningTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 14);

    @Mock
    private CurrentRoundFinder currentRoundFinder;
    @Mock
    private ApplicationRepository applicationRepository;
    @Mock
    private ResultRepository resultRepository;
    @Mock
    private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;

    @InjectMocks
    private ResultAdminService service;

    private Round round;
    private Applicant applicant;
    private Application application;

    @BeforeEach
    void setUp() {
        round = Round.builder().build();
        RoundPart backend = RoundPart.builder().round(round).part("백엔드").headCount(10).build();
        applicant = Applicant.builder().name("지원자").build();
        ReflectionTestUtils.setField(applicant, "id", 1L);
        application = Application.builder().applicant(applicant).roundPart(backend).build();
        ReflectionTestUtils.setField(application, "id", 10L);
        Result result = Result.builder()
                .application(application).applicant(applicant).documentResult(ApplicationResult.PASS).build();

        given(currentRoundFinder.find()).willReturn(round);
        given(applicationRepository.findByIdAndRoundPart_Round(10L, round)).willReturn(Optional.of(application));
        given(resultRepository.findByApplication(application)).willReturn(Optional.of(result));
        given(resultRepository.countOthersAtSameInterviewDate(any(), any(), any())).willReturn(0L);
    }

    /** 10:00~18:00, 2시간 단위에서 10:00~12:00 칸을 고른 지원자 */
    @ParameterizedTest
    @ValueSource(strings = {"10:00", "10:15", "10:30", "11:59"})
    void 고른_칸_안이면_칸_시작이_아니어도_경고하지_않는다(String time) {
        givenSetting(2, LocalTime.of(18, 0));
        givenPicked(DAY.atTime(10, 0));

        assertThat(warningTypes(DAY.atTime(LocalTime.parse(time)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"09:59", "12:00", "13:00"})
    void 고른_칸_밖이면_경고한다_칸_끝_시각은_포함하지_않는다(String time) {
        givenSetting(2, LocalTime.of(18, 0));
        givenPicked(DAY.atTime(10, 0));

        assertThat(warningTypes(DAY.atTime(LocalTime.parse(time)))).containsExactly(WarningType.OUT_OF_AVAILABLE_TIME);
    }

    @Test
    void 하루_종료_시각에서_잘린_마지막_칸은_종료_시각까지만_가능_시간이다() {
        givenSetting(3, LocalTime.of(18, 0)); // 10-13, 13-16, 16-18(잘림)
        givenPicked(DAY.atTime(16, 0));

        assertThat(warningTypes(DAY.atTime(17, 30))).isEmpty();
        assertThat(warningTypes(DAY.atTime(18, 0))).containsExactly(WarningType.OUT_OF_AVAILABLE_TIME);
    }

    @Test
    void 다른_날짜의_같은_시각은_가능_시간이_아니다() {
        givenSetting(2, LocalTime.of(18, 0));
        givenPicked(DAY.atTime(10, 0));

        assertThat(warningTypes(DAY.plusDays(1).atTime(10, 30))).containsExactly(WarningType.OUT_OF_AVAILABLE_TIME);
    }

    @Test
    void 선택_단위가_없는_예전_데이터면_칸_시작과_같을_때만_가능_시간이다() {
        givenPicked(DAY.atTime(10, 0)); // 면접 설정 없음

        assertThat(warningTypes(DAY.atTime(10, 0))).isEmpty();
        assertThat(warningTypes(DAY.atTime(10, 15))).containsExactly(WarningType.OUT_OF_AVAILABLE_TIME);
    }

    private void givenSetting(int slotHours, LocalTime dailyEndTime) {
        round.updateInterviewTimeSetting(DAY, DAY.plusDays(1), LocalTime.of(10, 0), dailyEndTime, slotHours);
    }

    private void givenPicked(LocalDateTime slotStart) {
        InterviewTime time = InterviewTime.builder().round(round).interviewDate(slotStart).build();
        given(applicantInterviewTimeRepository.findAllByApplicantAndInterviewTime_Round(applicant, round))
                .willReturn(List.of(ApplicantInterviewTime.builder().applicant(applicant).interviewTime(time).build()));
    }

    private List<WarningType> warningTypes(LocalDateTime fixedInterviewDate) {
        InterviewScheduleResponse response = service.updateInterviewSchedule(10L,
                new InterviewScheduleRequest(fixedInterviewDate, "310관 728호"));
        return response.warnings().stream().map(InterviewScheduleResponse.Warning::type).toList();
    }
}
