package com.example.cau_likelion_spring.recruitment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 면접 가능 시간 설정 저장·미리보기 요청.
 * 모집공고의 면접 일정(interviewStartDate~interviewDeadLine)과는 별개로 입력받는다.
 * ableStartDate~ableEndDate의 매일 ableStartTime~ableEndTime을 앞에서부터 timeUnit(시간) 단위로 나눈다.
 * 예) 10:00~18:00, 2시간 → 10-12, 12-14, 14-16, 16-18
 *     10:00~18:00, 3시간 → 10-13, 13-16, 16-18 (남는 시간은 짧은 마지막 칸)
 */
@Schema(description = "면접 가능 시간 설정 (기간 + 하루 시간 범위 + 선택 단위)")
public record InterviewTimeSettingRequest(
        @Schema(description = "면접 가능 시작일", example = "2027-03-14")
        @NotNull LocalDate ableStartDate,

        @Schema(description = "면접 가능 종료일 (포함)", example = "2027-03-16")
        @NotNull LocalDate ableEndDate,

        @Schema(description = "하루 면접 가능 시작 시각", example = "10:00")
        @NotNull LocalTime ableStartTime,

        @Schema(description = "하루 면접 가능 종료 시각 (마지막 칸이 끝나는 시각)", example = "18:00")
        @NotNull LocalTime ableEndTime,

        @Schema(description = "선택 단위(시간). 1, 2, 3만 가능", example = "2", allowableValues = {"1", "2", "3"})
        @NotNull @Min(1) @Max(3) Integer timeUnit
) {
}
