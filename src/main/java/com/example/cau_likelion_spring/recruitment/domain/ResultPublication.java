package com.example.cau_likelion_spring.recruitment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 결과 공개 운영 정보 (회차의 값 타입, recruitment_round 테이블의 컬럼으로 펼쳐서 저장).
 * 지원자에게 실제로 결과가 열리는 예약 시각이다. 공고에 안내하는 발표 예정일은 NoticeSchedule에 따로 있다.
 * 공개 상태는 별도 컬럼 없이 예약 시각과 현재 시각으로 판정한다 (ResultPublishStatus).
 * 불변 객체: 바꿀 때는 새 객체로 교체한다.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ResultPublication {

    /** 서류 결과 공개 예약 시각 (비어 있으면 예약 전 = 입력 중, 이 시각이 지나면 공개) */
    @Column(name = "document_result_publish_at")
    private LocalDateTime documentPublishAt;

    /** 최종 결과 공개 예약 시각 (비어 있으면 예약 전 = 입력 중, 이 시각이 지나면 공개) */
    @Column(name = "final_result_publish_at")
    private LocalDateTime finalPublishAt;

    /** 결과 확인 종료 일시 = 회차 종료 (최종 결과 예약 때 함께 정해진다) */
    @Column(name = "result_check_end_at")
    private LocalDateTime resultCheckEndAt;

    private ResultPublication(LocalDateTime documentPublishAt, LocalDateTime finalPublishAt,
                              LocalDateTime resultCheckEndAt) {
        this.documentPublishAt = documentPublishAt;
        this.finalPublishAt = finalPublishAt;
        this.resultCheckEndAt = resultCheckEndAt;
    }

    static ResultPublication empty() {
        return new ResultPublication(null, null, null);
    }

    /** 결과 확인 종료일만 정해진 상태 (테스트·회차 생성용) */
    static ResultPublication closingAt(LocalDateTime resultCheckEndAt) {
        return new ResultPublication(null, null, resultCheckEndAt);
    }

    public ResultPublishStatus getDocumentStatus(LocalDateTime now) {
        return ResultPublishStatus.of(documentPublishAt, now);
    }

    public ResultPublishStatus getFinalStatus(LocalDateTime now) {
        return ResultPublishStatus.of(finalPublishAt, now);
    }

    /** 결과 확인이 끝났는지 (종료일이 비어 있으면 진행 중으로 본다) */
    public boolean isResultCheckClosed(LocalDateTime now) {
        return resultCheckEndAt != null && now.isAfter(resultCheckEndAt);
    }

    ResultPublication reserveDocument(LocalDateTime publishAt) {
        return new ResultPublication(publishAt, finalPublishAt, resultCheckEndAt);
    }

    ResultPublication cancelDocument() {
        return new ResultPublication(null, finalPublishAt, resultCheckEndAt);
    }

    /** 최종 결과 예약 (결과 확인 종료일 함께 설정) */
    ResultPublication reserveFinal(LocalDateTime publishAt, LocalDateTime resultCheckEndAt) {
        return new ResultPublication(documentPublishAt, publishAt, resultCheckEndAt);
    }

    /** 최종 결과 예약 취소 (결과 확인 종료일도 비운다) */
    ResultPublication cancelFinal() {
        return new ResultPublication(documentPublishAt, null, null);
    }
}
