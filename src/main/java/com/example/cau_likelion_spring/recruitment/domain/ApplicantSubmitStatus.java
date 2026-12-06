package com.example.cau_likelion_spring.recruitment.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.LocalDateTime;

/**
 * 지원자의 지원서 제출 상태 (백오피스 지원자 목록 표시용, DB에 저장하지 않고 계산한다).
 * 지원자 계정은 0단계(이메일 본인 확인)를 마쳐야 생기므로, 목록의 지원자는 모두 0단계 완료 상태다.
 * 제출 전이면 접수 마감 전까지는 작성 중(제출 독려 연락 대상), 마감이 지나면 미제출이다.
 * 지각 여부는 제출 일시가 서류 접수 마감 시각보다 뒤인지로 판정한다
 * (마감 후 제출은 폼 진입 시각이 마감 전인 지원자만 가능, ApplicationService.validateSubmitTime).
 */
@Getter
@RequiredArgsConstructor
public enum ApplicantSubmitStatus {
    IN_PROGRESS("작성 중"),
    NOT_SUBMITTED("미제출"),
    SUBMITTED("정상 제출"),
    LATE_SUBMITTED("지각 제출");

    private final String label;

    /** application이 null이면 제출 전 (마감 전이면 작성 중, 마감 후면 미제출) */
    public static ApplicantSubmitStatus of(Application application, LocalDateTime applyEndAt, LocalDateTime now) {
        if (application == null) {
            boolean beforeApplyEnd = applyEndAt == null || !now.isAfter(applyEndAt);
            return beforeApplyEnd ? IN_PROGRESS : NOT_SUBMITTED;
        }
        LocalDateTime submitAt = application.getSubmitAt();
        boolean late = submitAt != null && applyEndAt != null && submitAt.isAfter(applyEndAt);
        return late ? LATE_SUBMITTED : SUBMITTED;
    }
}
