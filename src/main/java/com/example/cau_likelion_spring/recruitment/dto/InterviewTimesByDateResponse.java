package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 면접 가능 시간 응답 (날짜별로 묶음).
 * 지원자는 times의 id를 골라 제출 API에 보낸다.
 * 칸은 time(시작)~endTime(끝)이다. endTime = 시작 + 선택 단위(timeUnit, 시간)이고,
 * 하루 종료 시각(ableEndTime)을 넘으면 종료 시각에서 끊는다 (10~18시, 3시간 → 마지막 칸 16-18).
 */
@Getter
@Builder
public class InterviewTimesByDateResponse {

    private LocalDate date;

    private List<TimeSlot> times;

    /** 저장된 칸 (timeUnit이 비어 있는 예전 데이터면 endTime은 null) */
    public static InterviewTimesByDateResponse of(LocalDate date, List<InterviewTime> interviewTimes,
                                                  Integer timeUnit, LocalTime ableEndTime) {
        return InterviewTimesByDateResponse.builder()
                .date(date)
                .times(interviewTimes.stream()
                        .map(interviewTime -> TimeSlot.of(interviewTime.getId(),
                                interviewTime.getInterviewDate().toLocalTime(), timeUnit, ableEndTime))
                        .toList())
                .build();
    }

    /** 저장 전 미리보기용 (id 없음) */
    public static InterviewTimesByDateResponse ofPreview(LocalDate date, List<LocalTime> startTimes,
                                                         Integer timeUnit, LocalTime ableEndTime) {
        return InterviewTimesByDateResponse.builder()
                .date(date)
                .times(startTimes.stream()
                        .map(startTime -> TimeSlot.of(null, startTime, timeUnit, ableEndTime))
                        .toList())
                .build();
    }

    @Getter
    @Builder
    public static class TimeSlot {

        private Long id;

        /** 칸 시작 시각 */
        private LocalTime time;

        /** 칸 끝 시각 */
        private LocalTime endTime;

        public static TimeSlot of(Long id, LocalTime time, Integer timeUnit, LocalTime ableEndTime) {
            return TimeSlot.builder()
                    .id(id)
                    .time(time)
                    .endTime(calculateEndTime(time, timeUnit, ableEndTime))
                    .build();
        }

        /** 시작 + 단위, 단 하루 종료 시각을 넘으면 종료 시각 (plusHours는 자정을 넘으면 0시로 돌아가므로 그 경우도 종료 시각) */
        private static LocalTime calculateEndTime(LocalTime time, Integer timeUnit, LocalTime ableEndTime) {
            if (timeUnit == null) {
                return null;
            }
            LocalTime endTime = time.plusHours(timeUnit);
            boolean overDayEnd = ableEndTime != null && (!endTime.isAfter(time) || endTime.isAfter(ableEndTime));
            return overDayEnd ? ableEndTime : endTime;
        }
    }
}
