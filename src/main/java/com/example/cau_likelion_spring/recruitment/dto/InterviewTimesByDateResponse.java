package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 면접 가능 시간 응답 (날짜별로 묶음).
 * 지원자는 times의 id를 골라 제출 API에 보낸다.
 * 칸은 startTime(시작)~endTime(끝)이다. endTime = 시작 + 선택 단위(slotHours, 시간)이고,
 * 하루 종료 시각(dailyEndTime)을 넘으면 종료 시각에서 끊는다 (10~18시, 3시간 → 마지막 칸 16-18).
 */
@Getter
@Builder
public class InterviewTimesByDateResponse {

    private LocalDate date;

    private List<TimeSlot> times;

    /** 저장된 칸들을 일시 순으로 정렬해 날짜별로 묶는다 (지원자가 고른 면접 가능 시간 표시용) */
    public static List<InterviewTimesByDateResponse> groupByDate(Collection<InterviewTime> interviewTimes,
                                                                 Integer slotHours, LocalTime dailyEndTime) {
        Map<LocalDate, List<InterviewTime>> timesByDate = interviewTimes.stream()
                .sorted(Comparator.comparing(InterviewTime::getInterviewDate))
                .collect(Collectors.groupingBy(time -> time.getInterviewDate().toLocalDate(),
                        LinkedHashMap::new, Collectors.toList()));
        return timesByDate.entrySet().stream()
                .map(entry -> of(entry.getKey(), entry.getValue(), slotHours, dailyEndTime))
                .toList();
    }

    /** 저장된 칸 (slotHours이 비어 있는 예전 데이터면 endTime은 null) */
    public static InterviewTimesByDateResponse of(LocalDate date, List<InterviewTime> interviewTimes,
                                                  Integer slotHours, LocalTime dailyEndTime) {
        return InterviewTimesByDateResponse.builder()
                .date(date)
                .times(interviewTimes.stream()
                        .map(interviewTime -> TimeSlot.of(interviewTime.getId(),
                                interviewTime.getInterviewDate().toLocalTime(), slotHours, dailyEndTime))
                        .toList())
                .build();
    }

    /** 저장 전 미리보기용 (id 없음) */
    public static InterviewTimesByDateResponse ofPreview(LocalDate date, List<LocalTime> startTimes,
                                                         Integer slotHours, LocalTime dailyEndTime) {
        return InterviewTimesByDateResponse.builder()
                .date(date)
                .times(startTimes.stream()
                        .map(startTime -> TimeSlot.of(null, startTime, slotHours, dailyEndTime))
                        .toList())
                .build();
    }

    @Getter
    @Builder
    public static class TimeSlot {

        private Long id;

        /** 칸 시작 시각 */
        private LocalTime startTime;

        /** 칸 끝 시각 */
        private LocalTime endTime;

        public static TimeSlot of(Long id, LocalTime time, Integer slotHours, LocalTime dailyEndTime) {
            return TimeSlot.builder()
                    .id(id)
                    .startTime(time)
                    .endTime(calculateEndTime(time, slotHours, dailyEndTime))
                    .build();
        }

        /** 시작 + 단위, 단 하루 종료 시각을 넘으면 종료 시각 (plusHours는 자정을 넘으면 0시로 돌아가므로 그 경우도 종료 시각) */
        private static LocalTime calculateEndTime(LocalTime time, Integer slotHours, LocalTime dailyEndTime) {
            if (slotHours == null) {
                return null;
            }
            LocalTime endTime = time.plusHours(slotHours);
            boolean overDayEnd = dailyEndTime != null && (!endTime.isAfter(time) || endTime.isAfter(dailyEndTime));
            return overDayEnd ? dailyEndTime : endTime;
        }
    }
}
