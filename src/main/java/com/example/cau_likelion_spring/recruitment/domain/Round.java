package com.example.cau_likelion_spring.recruitment.domain;

import com.example.cau_likelion_spring.global.common.BaseTimeEntity;
import com.example.cau_likelion_spring.organization.domain.Generation;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 모집 회차 (= 모집공고).
 * 회차와 공고가 1:1이라 별도 Notice 엔티티를 두지 않고, 공고 정보도 이 엔티티에서 관리한다.
 * "round"는 MySQL의 ROUND() 함수명과 같아 헷갈리고 의미도 일반적이라,
 * recruitment_ 접두어를 붙인 테이블명을 명시한다.
 */
@Entity
@Table(name = "recruitment_round")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Round extends BaseTimeEntity {

    /** 불합격자·미제출자 보관 기간 (모집 종료일로부터, 개월) */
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

    /** 서류 접수 **/
    private LocalDateTime startDate;
    private LocalDateTime deadLine;

    /** 면접 **/
    private LocalDateTime interviewStartDate;
    private LocalDateTime interviewDeadLine;

    /**
     * 모집공고에 안내하는 서류 결과 발표 예정일 (모집공고 일정 API에서 입력).
     * 실제로 지원자에게 결과가 공개되는 시각은 documentResultPublishAt이다.
     */
    private LocalDateTime documentResultDate;

    /** 서류 결과 공개 예약 시각 (비어 있으면 예약 전 = 입력 중, 이 시각이 지나면 공개) */
    private LocalDateTime documentResultPublishAt;

    /**
     * 모집공고에 안내하는 최종 결과 발표 예정일 (모집공고 일정 API에서 입력).
     * 실제로 지원자에게 최종 결과가 공개되는 시각은 finalResultDate(공개 예약 시각)이다.
     */
    private LocalDateTime finalResultAnnounceDate;

    /**
     * 최종 결과 공개 예약 시각 (비어 있으면 예약 전 = 입력 중, 이 시각이 지나면 공개).
     * 공고 안내용 발표 예정일은 finalResultAnnounceDate다 (이 값을 채우면 결과 입력이 잠기므로 공고에서 받지 않는다).
     */
    private LocalDateTime finalResultDate;

    /** 결과 확인 종료일 (최종 결과 예약 시 함께 설정) */
    private LocalDateTime resultCheckDeadLine;

    /** ot **/
    private LocalDateTime otDate;

    /**
     * 모집공고 일정 항목별 노출 여부 (모집공고 일정 API에서 입력).
     * 꺼진 항목은 날짜가 비어 있을 수 있고, 지원자 화면에서는 켜진 항목만 보여준다.
     * 서류접수 시작·마감은 항상 노출하므로 토글이 없다. 공고 등록 전(회차만 만든 상태)에는 모두 false다.
     * DB 기본값을 0으로 둬서 SQL로 회차를 직접 넣을 때도 값 없이 들어가게 한다.
     */
    @ColumnDefault("0")
    private boolean documentResultVisible;
    @ColumnDefault("0")
    private boolean interviewVisible;
    @ColumnDefault("0")
    private boolean finalResultVisible;
    @ColumnDefault("0")
    private boolean otVisible;

    /**
     * 면접 가능 시간 설정 (관리자가 백오피스에서 입력, 비어 있으면 미설정).
     * 모집공고에 안내하는 면접 일정(interviewStartDate~interviewDeadLine)과는 별개로,
     * ableStartDate~ableEndDate의 매일 ableStartTime~ableEndTime을 앞에서부터 timeUnit(시간) 단위로 나눠 InterviewTime을 만든다.
     * 예) 10:00~18:00, 2시간 → 10-12, 12-14, 14-16, 16-18 / 3시간 → 10-13, 13-16, 16-18 (남는 시간은 짧은 마지막 칸)
     */
    private LocalDate ableStartDate;
    private LocalDate ableEndDate;
    private LocalTime ableStartTime;
    private LocalTime ableEndTime;

    /** 선택 단위 (시간, 1~3) */
    private Integer timeUnit;

    @Builder
    public Round(Generation generation, LocalDateTime startDate, LocalDateTime deadLine,
                 LocalDateTime interviewStartDate, LocalDateTime interviewDeadLine,
                 LocalDateTime documentResultDate, LocalDateTime finalResultDate,
                 LocalDateTime resultCheckDeadLine, LocalDateTime otDate) {
        this.generation = generation;
        this.startDate = startDate;
        this.deadLine = deadLine;
        this.interviewStartDate = interviewStartDate;
        this.interviewDeadLine = interviewDeadLine;
        this.documentResultDate = documentResultDate;
        this.finalResultDate = finalResultDate;
        this.resultCheckDeadLine = resultCheckDeadLine;
        this.otDate = otDate;
    }

    /**
     * 회차명 (연결된 기수 번호 기준, 예: "14기"). 기수가 없는 예전 회차면 null.
     * 이름을 따로 저장하지 않고 기수에서 만든다 (대시보드·결과 조회 응답에서 사용).
     */
    public String getName() {
        return generation == null ? null : generation.getNumber() + "기";
    }

    /** 서류 접수가 시작됐는지 (시작일이 비어 있으면 아직 일정 미정 → 시작 전으로 본다) */
    public boolean isApplyStarted(LocalDateTime now) {
        return startDate != null && !now.isBefore(startDate);
    }

    /** 지금이 서류 접수 기간인지 (시작·마감 모두 포함, 일정이 비어 있으면 접수 기간 아님) */
    public boolean isInApplyPeriod(LocalDateTime now) {
        return isApplyStarted(now) && deadLine != null && !now.isAfter(deadLine);
    }

    /** 모집공고가 등록됐는지 (회차는 기수 생성 때 일정 없이 만들어지고, 모집공고 등록 때 일정이 채워진다) */
    public boolean isNoticeRegistered() {
        return startDate != null;
    }

    /** 모집공고 일정 저장·수정 (서류접수 시작·마감, 서류 결과발표, 면접 시작·종료, 최종 결과발표, OT) */
    public void updateNoticeSchedule(LocalDateTime startDate, LocalDateTime deadLine,
                                     LocalDateTime documentResultDate,
                                     LocalDateTime interviewStartDate, LocalDateTime interviewDeadLine,
                                     LocalDateTime finalResultAnnounceDate, LocalDateTime otDate) {
        this.startDate = startDate;
        this.deadLine = deadLine;
        this.documentResultDate = documentResultDate;
        this.interviewStartDate = interviewStartDate;
        this.interviewDeadLine = interviewDeadLine;
        this.finalResultAnnounceDate = finalResultAnnounceDate;
        this.otDate = otDate;
    }

    /** 면접 가능 시간 설정 저장 (시간 칸 재생성은 InterviewTimeSettingService) */
    public void updateInterviewTimeSetting(LocalDate ableStartDate, LocalDate ableEndDate,
                                           LocalTime ableStartTime, LocalTime ableEndTime, Integer timeUnit) {
        this.ableStartDate = ableStartDate;
        this.ableEndDate = ableEndDate;
        this.ableStartTime = ableStartTime;
        this.ableEndTime = ableEndTime;
        this.timeUnit = timeUnit;
    }

    /** 모집공고 일정 항목별 노출 여부 저장·수정 (서류 결과발표, 면접, 최종 결과발표, OT) */
    public void updateNoticeVisibility(boolean documentResultVisible, boolean interviewVisible,
                                       boolean finalResultVisible, boolean otVisible) {
        this.documentResultVisible = documentResultVisible;
        this.interviewVisible = interviewVisible;
        this.finalResultVisible = finalResultVisible;
        this.otVisible = otVisible;
    }

    public ResultPublishStatus getDocumentPublishStatus(LocalDateTime now) {
        return ResultPublishStatus.of(documentResultPublishAt, now);
    }

    /** 서류 결과 공개 예약 */
    public void reserveDocumentResult(LocalDateTime publishAt) {
        this.documentResultPublishAt = publishAt;
    }

    /** 서류 결과 공개 예약 취소 (입력 중으로 복귀) */
    public void cancelDocumentResultReservation() {
        this.documentResultPublishAt = null;
    }

    /** 서류 결과 공개 예약 중인지 (예약 중에는 서류 결과·면접 일정·서류 문구를 수정할 수 없다) */
    public boolean isDocumentResultLocked(LocalDateTime now) {
        return getDocumentPublishStatus(now) == ResultPublishStatus.RESERVED;
    }

    public ResultPublishStatus getFinalPublishStatus(LocalDateTime now) {
        return ResultPublishStatus.of(finalResultDate, now);
    }

    /** 최종 결과 공개 예약 중인지 (예약 중에는 면접 결과·최종 문구를 수정할 수 없다) */
    public boolean isFinalResultLocked(LocalDateTime now) {
        return getFinalPublishStatus(now) == ResultPublishStatus.RESERVED;
    }

    /** 최종 결과 공개 예약 (결과 확인 종료일 함께 설정) */
    public void reserveFinalResult(LocalDateTime publishAt, LocalDateTime resultCheckDeadLine) {
        this.finalResultDate = publishAt;
        this.resultCheckDeadLine = resultCheckDeadLine;
    }

    /** 결과 확인이 끝났는지 = 회차 종료 (종료일은 최종 결과 예약 때 정해지고, 비어 있으면 진행 중으로 본다) */
    public boolean isResultCheckClosed(LocalDateTime now) {
        return resultCheckDeadLine != null && now.isAfter(resultCheckDeadLine);
    }

    /**
     * 불합격자·미제출자 보관 기간이 지났는지 (모집 종료일 = 결과 확인 종료일로부터 3개월 경과).
     * 종료일이 비어 있으면(최종 결과 예약 전) 지나지 않은 것으로 본다.
     */
    public boolean isNonPassedRetentionExpired(LocalDateTime now) {
        return resultCheckDeadLine != null && now.isAfter(resultCheckDeadLine.plusMonths(NON_PASSED_RETENTION_MONTHS));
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

    /** 최종 결과 공개 예약 취소 (입력 중으로 복귀, 결과 확인 종료일도 비운다) */
    public void cancelFinalResultReservation() {
        this.finalResultDate = null;
        this.resultCheckDeadLine = null;
    }
}
