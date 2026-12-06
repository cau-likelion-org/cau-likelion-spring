package com.example.cau_likelion_spring.recruitment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 면접 가능 시간 설정 (회차의 값 타입, recruitment_round 테이블의 컬럼으로 펼쳐서 저장. 비어 있으면 미설정).
 * 공고에 안내하는 면접 일정(NoticeSchedule)과는 별개로,
 * startDate~endDate의 매일 dailyStartTime~dailyEndTime을 앞에서부터 slotHours(시간) 단위로 나눠 InterviewTime을 만든다.
 * 예) 10:00~18:00, 2시간 → 10-12, 12-14, 14-16, 16-18 / 3시간 → 10-13, 13-16, 16-18 (남는 시간은 짧은 마지막 칸)
 * 불변 객체: 바꿀 때는 새 객체로 교체한다 (시간 칸 재생성은 InterviewTimeSettingService).
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InterviewTimeSetting {

    /** 면접 가능 날짜 범위 */
    @Column(name = "interview_setting_start_date")
    private LocalDate startDate;
    @Column(name = "interview_setting_end_date")
    private LocalDate endDate;

    /** 하루 중 면접 가능 시간 범위 */
    @Column(name = "interview_setting_daily_start_time")
    private LocalTime dailyStartTime;
    @Column(name = "interview_setting_daily_end_time")
    private LocalTime dailyEndTime;

    /** 시간 칸 하나의 길이 (시간, 1~3) */
    @Column(name = "interview_setting_slot_hours")
    private Integer slotHours;

    private InterviewTimeSetting(LocalDate startDate, LocalDate endDate,
                                 LocalTime dailyStartTime, LocalTime dailyEndTime, Integer slotHours) {
        this.startDate = startDate;
        this.endDate = endDate;
        this.dailyStartTime = dailyStartTime;
        this.dailyEndTime = dailyEndTime;
        this.slotHours = slotHours;
    }

    public static InterviewTimeSetting of(LocalDate startDate, LocalDate endDate,
                                          LocalTime dailyStartTime, LocalTime dailyEndTime, Integer slotHours) {
        return new InterviewTimeSetting(startDate, endDate, dailyStartTime, dailyEndTime, slotHours);
    }

    static InterviewTimeSetting empty() {
        return new InterviewTimeSetting(null, null, null, null, null);
    }
}
