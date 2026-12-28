package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantSubmitStatus;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 백오피스 전체 지원자 목록의 한 줄.
 * 제출 전(작성 중·미제출) 지원자는 이름·이메일·전화번호만 있고, 지원서 정보(applicationId·학번·학과·파트·제출 일시)가 null이다.
 * 결과는 운영진이 입력하기 전이면 null이다.
 */
@Schema(description = "백오피스 지원자 목록 항목")
public record ApplicantSummaryResponse(
        @Schema(description = "지원자 id", example = "1")
        Long applicantId,

        @Schema(description = "지원서 id (미제출이면 null). 결과 입력 API에 쓰는 id", example = "3")
        Long applicationId,

        @Schema(description = "이름", example = "홍길동")
        String name,

        @Schema(description = "학번 (미제출이면 null)", example = "20241234")
        String studentNumber,

        @Schema(description = "학과 (미제출이면 null)", example = "소프트웨어학부")
        String department,

        @Schema(description = "지원 파트 id (미제출이면 null). 파트 필터에 쓰는 id", example = "2")
        Long roundPartId,

        @Schema(description = "지원 파트 (미제출이면 null)", example = "백엔드")
        String part,

        @Schema(description = "이메일", example = "applicant@cau.ac.kr")
        String email,

        @Schema(description = "전화번호", example = "010-1234-5678")
        String phone,

        @Schema(description = "제출 상태 (IN_PROGRESS 작성 중: 마감 전 미제출, NOT_SUBMITTED 미제출: 마감 후 미제출, "
                + "SUBMITTED 정상 제출, LATE_SUBMITTED 지각 제출)",
                example = "SUBMITTED")
        ApplicantSubmitStatus submitStatus,

        @Schema(description = "제출 일시 (미제출이면 null)", example = "2027-03-05T14:30:00")
        LocalDateTime submittedAt,

        @Schema(description = "서류 결과 (PASS/FAIL, 미입력이면 null)", example = "PASS")
        ApplicationResult documentResult,

        @Schema(description = "면접 결과 (PASS/FAIL, 미입력이면 null)", example = "FAIL")
        ApplicationResult finalResult,

        @Schema(description = "확정 면접 일시 (미입력이면 null)", example = "2027-03-14T15:30:00")
        LocalDateTime fixedInterviewDate,

        @Schema(description = "확정 면접 장소 (미입력이면 null)", example = "310관 728호")
        String fixedInterviewSpot
) {
    /** application·result는 없으면 null */
    public static ApplicantSummaryResponse of(Applicant applicant, Application application, Result result,
                                              LocalDateTime applyEndAt, LocalDateTime now) {
        return new ApplicantSummaryResponse(
                applicant.getId(),
                application == null ? null : application.getId(),
                applicant.getName(),
                application == null ? null : application.getStudentNumber(),
                application == null ? null : application.getDepartment(),
                application == null ? null : application.getRoundPart().getId(),
                application == null ? null : application.getRoundPart().getPart(),
                applicant.getEmail(),
                applicant.getPhone(),
                ApplicantSubmitStatus.of(application, applyEndAt, now),
                application == null ? null : application.getSubmitAt(),
                result == null ? null : result.getDocumentResult(),
                result == null ? null : result.getFinalResult(),
                result == null ? null : result.getFixedInterviewDate(),
                result == null ? null : result.getFixedInterviewSpot());
    }
}
