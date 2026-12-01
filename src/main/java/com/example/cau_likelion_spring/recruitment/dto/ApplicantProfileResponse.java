package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import io.swagger.v3.oas.annotations.media.Schema;

/** 백오피스 지원자 정보 수정 응답 (저장된 값) */
@Schema(description = "수정된 지원자 정보")
public record ApplicantProfileResponse(
        @Schema(description = "지원자 id", example = "1")
        Long applicantId,

        @Schema(description = "이름", example = "홍길동")
        String name,

        @Schema(description = "전화번호", example = "01012345678")
        String phone,

        @Schema(description = "이메일 (로그인 이메일)", example = "applicant@cau.ac.kr")
        String email
) {
    public static ApplicantProfileResponse from(Applicant applicant) {
        return new ApplicantProfileResponse(applicant.getId(), applicant.getName(), applicant.getPhone(),
                applicant.getEmail());
    }
}
