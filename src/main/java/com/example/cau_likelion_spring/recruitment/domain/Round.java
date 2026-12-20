package com.example.cau_likelion_spring.recruitment.domain;

import com.example.cau_likelion_spring.global.common.BaseTimeEntity;
import com.example.cau_likelion_spring.organization.domain.Generation;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 모집 회차 (= 모집공고).
 * 회차와 공고가 1:1이라 별도 Notice 엔티티를 두지 않고, 공고 정보도 이 엔티티에서 관리한다.
 * "round"는 MySQL의 ROUND() 함수명과 같아 헷갈리고 의미도 일반적이라,
 * recruitment_ 접두어를 붙인 테이블명을 명시한다.
 *
 * 회차 정보는 용도별 값 타입(@Embeddable)으로 묶는다. 테이블은 recruitment_round 하나 그대로다.
 * - applyPeriod: 서류 접수 기간 (지원 가능 여부·지각 판정·설정 잠금 기준)
 * - noticeSchedule: 모집공고 안내 일정과 항목별 노출 여부 (보여주기만 하는 값)
 * - resultPublication: 결과 공개 예약 시각과 결과 확인 종료일 (실제 공개·회차 종료 기준)
 * - interviewTimeSetting: 면접 가능 시간 설정 (InterviewTime 생성 기준)
 * 이름 규칙: 일시(LocalDateTime)는 ~At, 날짜(LocalDate)는 ~Date, 시각(LocalTime)은 ~Time, 기간은 start~/end~.
 *
 * DB에서 한 묶음의 컬럼이 모두 비어 있으면 JPA가 그 묶음을 null로 채우므로, getter는 빈 객체를 대신 돌려준다.
 */
@Entity
@Table(name = "recruitment_round")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Round extends BaseTimeEntity {

    /** 불합격자·미제출자 보관 기간 (모집 종료일 = 최종 결과 공개 일시로부터, 개월) */
    public static final int NON_PASSED_RETENTION_MONTHS = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 이 회차에서 모집하는 기수 (회차 하나 = 기수 하나).
     * 모집공고 등록 때 입력받지 않고, 새 기수가 생성될 때 회차와 함께 채운다 (RoundService).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "generation_id")
    private Generation generation;

    @Embedded
    private ApplyPeriod applyPeriod;

    @Embedded
    private NoticeSchedule noticeSchedule;

    @Embedded
    private ResultPublication resultPublication;

    @Embedded
    private InterviewTimeSetting interviewTimeSetting;

    @Builder
    public Round(Generation generation, LocalDateTime applyStartAt, LocalDateTime applyEndAt,
                 LocalDateTime resultCheckEndAt) {
        this.generation = generation;
        this.applyPeriod = ApplyPeriod.of(applyStartAt, applyEndAt);
        this.noticeSchedule = NoticeSchedule.empty();
        this.resultPublication = ResultPublication.closingAt(resultCheckEndAt);
        this.interviewTimeSetting = InterviewTimeSetting.empty();
    }

    public ApplyPeriod getApplyPeriod() {
        return applyPeriod != null ? applyPeriod : ApplyPeriod.empty();
    }

    public NoticeSchedule getNoticeSchedule() {
        return noticeSchedule != null ? noticeSchedule : NoticeSchedule.empty();
    }

    public ResultPublication getResultPublication() {
        return resultPublication != null ? resultPublication : ResultPublication.empty();
    }

    public InterviewTimeSetting getInterviewTimeSetting() {
        return interviewTimeSetting != null ? interviewTimeSetting : InterviewTimeSetting.empty();
    }

    /**
     * 회차명 (연결된 기수 번호 기준, 예: "14기"). 기수가 없는 예전 회차면 null.
     * 이름을 따로 저장하지 않고 기수에서 만든다 (대시보드·결과 조회 응답에서 사용).
     */
    public String getName() {
        return generation == null ? null : generation.getNumber() + "기";
    }

    // ===== 서류 접수 =====

    /** 서류 접수가 시작됐는지 (시작일이 비어 있으면 아직 일정 미정 → 시작 전으로 본다) */
    public boolean isApplyStarted(LocalDateTime now) {
        return getApplyPeriod().isStarted(now);
    }

    /** 지금이 서류 접수 기간인지 (시작·마감 모두 포함, 일정이 비어 있으면 접수 기간 아님) */
    public boolean isInApplyPeriod(LocalDateTime now) {
        return getApplyPeriod().isOpen(now);
    }

    // ===== 모집공고 =====

    /** 모집공고가 등록됐는지 (회차는 기수 생성 때 일정 없이 만들어지고, 모집공고 등록 때 일정이 채워진다) */
    public boolean isNoticeRegistered() {
        return getApplyPeriod().getStartAt() != null;
    }

    /** 모집공고 일정 저장·수정 (서류접수 시작·마감, 서류 결과발표, 면접 시작·종료, 최종 결과발표, OT) */
    public void updateNoticeSchedule(LocalDateTime applyStartAt, LocalDateTime applyEndAt,
                                     LocalDateTime documentResultAt,
                                     LocalDateTime interviewStartAt, LocalDateTime interviewEndAt,
                                     LocalDateTime finalResultAt, LocalDateTime otAt) {
        this.applyPeriod = ApplyPeriod.of(applyStartAt, applyEndAt);
        this.noticeSchedule = getNoticeSchedule()
                .withDates(documentResultAt, interviewStartAt, interviewEndAt, finalResultAt, otAt);
    }

    /** 모집공고 일정 항목별 노출 여부 저장·수정 (서류 결과발표, 면접, 최종 결과발표, OT) */
    public void updateNoticeVisibility(boolean documentResultVisible, boolean interviewVisible,
                                       boolean finalResultVisible, boolean otVisible) {
        this.noticeSchedule = getNoticeSchedule()
                .withVisibility(documentResultVisible, interviewVisible, finalResultVisible, otVisible);
    }

    // ===== 면접 가능 시간 =====

    /** 면접 가능 시간 설정 저장 (시간 칸 재생성은 InterviewTimeSettingService) */
    public void updateInterviewTimeSetting(LocalDate startDate, LocalDate endDate,
                                           LocalTime dailyStartTime, LocalTime dailyEndTime, Integer slotHours) {
        this.interviewTimeSetting = InterviewTimeSetting.of(startDate, endDate, dailyStartTime, dailyEndTime, slotHours);
    }

    // ===== 결과 공개 =====

    public ResultPublishStatus getDocumentPublishStatus(LocalDateTime now) {
        return getResultPublication().getDocumentStatus(now);
    }

    public ResultPublishStatus getFinalPublishStatus(LocalDateTime now) {
        return getResultPublication().getFinalStatus(now);
    }

    /** 서류 결과 공개 예약 중인지 (예약 중에는 서류 결과·면접 일정·서류 문구를 수정할 수 없다) */
    public boolean isDocumentResultLocked(LocalDateTime now) {
        return getDocumentPublishStatus(now) == ResultPublishStatus.RESERVED;
    }

    /** 최종 결과 공개 예약 중인지 (예약 중에는 면접 결과·최종 문구를 수정할 수 없다) */
    public boolean isFinalResultLocked(LocalDateTime now) {
        return getFinalPublishStatus(now) == ResultPublishStatus.RESERVED;
    }

    /** 서류 결과 공개 예약 */
    public void reserveDocumentResult(LocalDateTime publishAt) {
        this.resultPublication = getResultPublication().reserveDocument(publishAt);
    }

    /** 서류 결과 공개 예약 취소 (입력 중으로 복귀) */
    public void cancelDocumentResultReservation() {
        this.resultPublication = getResultPublication().cancelDocument();
    }

    /** 최종 결과 공개 예약 (결과 확인 종료일 함께 설정) */
    public void reserveFinalResult(LocalDateTime publishAt, LocalDateTime resultCheckEndAt) {
        this.resultPublication = getResultPublication().reserveFinal(publishAt, resultCheckEndAt);
    }

    /** 최종 결과 공개 예약 취소 (입력 중으로 복귀, 결과 확인 종료일도 비운다) */
    public void cancelFinalResultReservation() {
        this.resultPublication = getResultPublication().cancelFinal();
    }

    // ===== 회차 종료·보관 기간 =====

    /** 결과 확인이 끝났는지 = 회차 종료 (종료일은 최종 결과 예약 때 정해지고, 비어 있으면 진행 중으로 본다) */
    public boolean isResultCheckClosed(LocalDateTime now) {
        return getResultPublication().isResultCheckClosed(now);
    }

    /**
     * 불합격자·미제출자 보관 기간이 지났는지 (모집 종료일 = 최종 결과 공개 일시로부터 3개월 경과).
     * 공고에 안내하는 발표 예정일(NoticeSchedule)이 아니라 실제 공개 일시를 기준으로 한다.
     * 공개 일시가 비어 있거나(최종 결과 예약 전) 결과 확인 기간이 끝나지 않았으면 지나지 않은 것으로 본다.
     */
    public boolean isNonPassedRetentionExpired(LocalDateTime now) {
        LocalDateTime finalPublishAt = getResultPublication().getFinalPublishAt();
        return finalPublishAt != null && isResultCheckClosed(now)
                && now.isAfter(finalPublishAt.plusMonths(NON_PASSED_RETENTION_MONTHS));
    }

    /**
     * 합격자 보관 기간이 지났는지 (활동 연도 = 회차 기수의 연도, 그 해 12월 31일 경과).
     * 회차가 끝나기 전이거나 기수·연도를 알 수 없으면 지나지 않은 것으로 본다.
     */
    public boolean isPassedRetentionExpired(LocalDateTime now) {
        if (!isResultCheckClosed(now) || generation == null || generation.getYear() == null) {
            return false;
        }
        return now.toLocalDate().isAfter(LocalDate.of(generation.getYear(), 12, 31));
    }
}
