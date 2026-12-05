package com.example.cau_likelion_spring.recruitment.dto;

import lombok.Builder;
import lombok.Getter;

/** 0단계 지원 상태 조회 응답 */
@Getter
@Builder
public class ApplicantStatusResponse {

    private Status status;

    public enum Status {
        /** 이번 회차에 계정 없음 → 계정 생성 진행 */
        NEW,
        /** 계정은 있고 지원서 제출 전 → 로그인 후 이어서 작성 */
        IN_PROGRESS,
        /** 지원서 제출 완료 → 지원 내역 확인 */
        APPLIED
    }

    public static ApplicantStatusResponse of(Status status) {
        return ApplicantStatusResponse.builder()
                .status(status)
                .build();
    }
}
