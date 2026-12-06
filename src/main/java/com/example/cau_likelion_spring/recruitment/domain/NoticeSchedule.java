package com.example.cau_likelion_spring.recruitment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDateTime;

/**
 * 모집공고에 안내하는 일정과 항목별 노출 여부 (회차의 값 타입, recruitment_round 테이블의 컬럼으로 펼쳐서 저장).
 * 지원자 화면에 보여주기만 하는 값이다. 실제로 결과가 공개되는 시각은 ResultPublication에 따로 있다.
 * 서류 접수 기간은 공고에도 나오지만 운영 로직의 기준이라 ApplyPeriod에 둔다.
 * 불변 객체: 바꿀 때는 새 객체로 교체한다.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoticeSchedule {

    /** 서류 결과 발표 예정 일시 */
    @Column(name = "notice_document_result_at")
    private LocalDateTime documentResultAt;

    /** 면접 시작·종료 일시 (면접 가능 시간 설정(InterviewTimeSetting)과는 별개인 안내용 일정) */
    @Column(name = "notice_interview_start_at")
    private LocalDateTime interviewStartAt;
    @Column(name = "notice_interview_end_at")
    private LocalDateTime interviewEndAt;

    /** 최종 결과 발표 예정 일시 */
    @Column(name = "notice_final_result_at")
    private LocalDateTime finalResultAt;

    /** OT 일시 */
    @Column(name = "notice_ot_at")
    private LocalDateTime otAt;

    /**
     * 항목별 노출 여부. 꺼진 항목은 날짜가 비어 있을 수 있고, 지원자 화면에서는 켜진 항목만 보여준다.
     * 서류 접수 시작·마감은 항상 노출하므로 토글이 없다. 공고 등록 전(회차만 만든 상태)에는 모두 false다.
     * DB 기본값을 0으로 둬서 SQL로 회차를 직접 넣을 때도 값 없이 들어가게 한다.
     */
    @ColumnDefault("0")
    @Column(name = "notice_document_result_visible")
    private boolean documentResultVisible;
    @ColumnDefault("0")
    @Column(name = "notice_interview_visible")
    private boolean interviewVisible;
    @ColumnDefault("0")
    @Column(name = "notice_final_result_visible")
    private boolean finalResultVisible;
    @ColumnDefault("0")
    @Column(name = "notice_ot_visible")
    private boolean otVisible;

    private NoticeSchedule(LocalDateTime documentResultAt, LocalDateTime interviewStartAt, LocalDateTime interviewEndAt,
                           LocalDateTime finalResultAt, LocalDateTime otAt,
                           boolean documentResultVisible, boolean interviewVisible,
                           boolean finalResultVisible, boolean otVisible) {
        this.documentResultAt = documentResultAt;
        this.interviewStartAt = interviewStartAt;
        this.interviewEndAt = interviewEndAt;
        this.finalResultAt = finalResultAt;
        this.otAt = otAt;
        this.documentResultVisible = documentResultVisible;
        this.interviewVisible = interviewVisible;
        this.finalResultVisible = finalResultVisible;
        this.otVisible = otVisible;
    }

    static NoticeSchedule empty() {
        return new NoticeSchedule(null, null, null, null, null, false, false, false, false);
    }

    /** 일정만 바꾼 새 객체 (노출 여부는 유지) */
    NoticeSchedule withDates(LocalDateTime documentResultAt, LocalDateTime interviewStartAt,
                             LocalDateTime interviewEndAt, LocalDateTime finalResultAt, LocalDateTime otAt) {
        return new NoticeSchedule(documentResultAt, interviewStartAt, interviewEndAt, finalResultAt, otAt,
                documentResultVisible, interviewVisible, finalResultVisible, otVisible);
    }

    /** 노출 여부만 바꾼 새 객체 (일정은 유지) */
    NoticeSchedule withVisibility(boolean documentResultVisible, boolean interviewVisible,
                                  boolean finalResultVisible, boolean otVisible) {
        return new NoticeSchedule(documentResultAt, interviewStartAt, interviewEndAt, finalResultAt, otAt,
                documentResultVisible, interviewVisible, finalResultVisible, otVisible);
    }
}
