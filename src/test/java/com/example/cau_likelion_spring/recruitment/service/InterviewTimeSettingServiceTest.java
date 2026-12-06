package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimeSettingRequest;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimeSettingResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewTimeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class InterviewTimeSettingServiceTest {

    private static final LocalDate START = LocalDate.of(2027, 3, 14);
    private static final LocalDate END = LocalDate.of(2027, 3, 15);

    @Mock
    private InterviewTimeRepository interviewTimeRepository;

    @Mock
    private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @InjectMocks
    private InterviewTimeSettingService service;

    @Test
    void 미리보기는_기간의_매일_시간_범위를_단위로_나눈_칸을_저장_없이_반환한다() {
        given(currentRoundFinder.find()).willReturn(notStartedRound());

        InterviewTimeSettingResponse response = service.preview(request("10:00", "18:00", 2));

        assertThat(response.getSlots()).extracting(InterviewTimesByDateResponse::getDate).containsExactly(START, END);
        List<InterviewTimesByDateResponse.TimeSlot> day = response.getSlots().get(0).getTimes();
        assertThat(day).extracting(InterviewTimesByDateResponse.TimeSlot::getStartTime)
                .containsExactly(time("10:00"), time("12:00"), time("14:00"), time("16:00"));
        assertThat(day).extracting(InterviewTimesByDateResponse.TimeSlot::getEndTime)
                .containsExactly(time("12:00"), time("14:00"), time("16:00"), time("18:00"));
        assertThat(day).extracting(InterviewTimesByDateResponse.TimeSlot::getId).containsOnlyNulls();
        verify(interviewTimeRepository, never()).saveAll(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void 저장하면_설정값을_회차에_넣고_기존_칸을_지운_뒤_새로_만든다() {
        Round round = notStartedRound();
        given(currentRoundFinder.find()).willReturn(round);

        service.saveSetting(request("10:00", "18:00", 2));

        assertThat(round.getInterviewTimeSetting().getStartDate()).isEqualTo(START);
        assertThat(round.getInterviewTimeSetting().getSlotHours()).isEqualTo(2);
        verify(interviewTimeRepository).deleteAllByRound(round);
        ArgumentCaptor<List<InterviewTime>> saved = ArgumentCaptor.forClass(List.class);
        verify(interviewTimeRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).hasSize(8)
                .extracting(InterviewTime::getInterviewDate)
                .startsWith(START.atTime(10, 0))
                .endsWith(END.atTime(16, 0));
    }

    @Test
    void 단위로_나눠떨어지지_않으면_앞에서부터_자르고_남는_시간은_짧은_마지막_칸이_된다() {
        given(currentRoundFinder.find()).willReturn(notStartedRound());

        List<InterviewTimesByDateResponse.TimeSlot> day =
                service.preview(request("10:00", "18:00", 3)).getSlots().get(0).getTimes();

        assertThat(day).extracting(InterviewTimesByDateResponse.TimeSlot::getStartTime)
                .containsExactly(time("10:00"), time("13:00"), time("16:00"));
        assertThat(day).extracting(InterviewTimesByDateResponse.TimeSlot::getEndTime)
                .containsExactly(time("13:00"), time("16:00"), time("18:00"));
    }

    @Test
    void 자정_가까이_끝나도_마지막_칸의_끝은_하루_종료_시각이다() {
        given(currentRoundFinder.find()).willReturn(notStartedRound());

        List<InterviewTimesByDateResponse.TimeSlot> day =
                service.preview(request("21:00", "23:30", 2)).getSlots().get(0).getTimes();

        assertThat(day).extracting(InterviewTimesByDateResponse.TimeSlot::getEndTime)
                .containsExactly(time("23:00"), time("23:30"));
    }

    @Test
    void 종료_시각이_시작_시각보다_빠르면_400() {
        given(currentRoundFinder.find()).willReturn(notStartedRound());

        assertThatThrownBy(() -> service.preview(request("18:00", "10:00", 1)))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_INTERVIEW_TIME_SETTING);
    }

    @Test
    void 서류_접수가_시작되면_저장할_수_없다() {
        Round round = Round.builder()
                .applyStartAt(LocalDateTime.now().minusDays(1))
                .applyEndAt(LocalDateTime.now().plusDays(1))
                .build();
        given(currentRoundFinder.find()).willReturn(round);

        assertThatThrownBy(() -> service.saveSetting(request("10:00", "18:00", 2)))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INTERVIEW_TIME_LOCKED);
        verify(interviewTimeRepository, never()).deleteAllByRound(any());
    }

    @Test
    void 시간을_고른_지원자가_있으면_저장할_수_없다() {
        Round round = notStartedRound();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantInterviewTimeRepository.existsByInterviewTime_Round(round)).willReturn(true);

        assertThatThrownBy(() -> service.saveSetting(request("10:00", "18:00", 2)))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INTERVIEW_TIME_LOCKED);
    }

    private Round notStartedRound() {
        return Round.builder()
                .applyStartAt(LocalDateTime.now().plusDays(7))
                .applyEndAt(LocalDateTime.now().plusDays(14))
                .build();
    }

    private InterviewTimeSettingRequest request(String startTime, String endTime, int unit) {
        return new InterviewTimeSettingRequest(START, END, time(startTime), time(endTime), unit);
    }

    private LocalTime time(String value) {
        return LocalTime.parse(value);
    }
}
