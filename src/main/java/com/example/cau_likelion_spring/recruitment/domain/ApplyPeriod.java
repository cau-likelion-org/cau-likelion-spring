package com.example.cau_likelion_spring.recruitment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 서류 접수 기간 (회차의 값 타입, recruitment_round 테이블의 컬럼으로 펼쳐서 저장).
 * 지원 가능 여부·지각 제출 판정·문항/면접 설정 잠금의 기준이라, 공고 안내용 일정(NoticeSchedule)과 따로 둔다.
 * 불변 객체: 바꿀 때는 새 객체로 교체한다.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApplyPeriod {

    /** 마감 후 지각 제출을 받아 주는 시간 (이후에는 제출 불가) */
    public static final Duration LATE_SUBMIT_GRACE = Duration.ofHours(1);

    /** 접수 시작 일시 (비어 있으면 공고 등록 전) */
    @Column(name = "apply_start_at")
    private LocalDateTime startAt;

    /** 접수 마감 일시 (이후 제출은 지각 제출) */
    @Column(name = "apply_end_at")
    private LocalDateTime endAt;

    private ApplyPeriod(LocalDateTime startAt, LocalDateTime endAt) {
        this.startAt = startAt;
        this.endAt = endAt;
    }

    public static ApplyPeriod of(LocalDateTime startAt, LocalDateTime endAt) {
        return new ApplyPeriod(startAt, endAt);
    }

    static ApplyPeriod empty() {
        return new ApplyPeriod(null, null);
    }

    /** 접수가 시작됐는지 (시작일이 비어 있으면 아직 일정 미정 → 시작 전으로 본다) */
    public boolean isStarted(LocalDateTime now) {
        return startAt != null && !now.isBefore(startAt);
    }

    /** 지금이 접수 기간인지 (시작·마감 모두 포함, 일정이 비어 있으면 접수 기간 아님) */
    public boolean isOpen(LocalDateTime now) {
        return isStarted(now) && endAt != null && !now.isAfter(endAt);
    }

    /** 지금이 지각 제출 가능 시간인지 (마감 직후 ~ 마감 + LATE_SUBMIT_GRACE, 끝 시각 포함) */
    public boolean isInLateSubmitWindow(LocalDateTime now) {
        return endAt != null && now.isAfter(endAt) && !now.isAfter(endAt.plus(LATE_SUBMIT_GRACE));
    }
}
