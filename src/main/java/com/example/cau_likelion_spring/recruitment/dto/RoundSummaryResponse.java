package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.Round;
import io.swagger.v3.oas.annotations.media.Schema;

/** 회차 목록 항목 (대시보드·지원자 관리 회차 선택 드롭다운용) */
@Schema(description = "회차 목록 항목")
public record RoundSummaryResponse(

        @Schema(description = "회차 id", example = "1")
        Long id,

        @Schema(description = "회차명", example = "14기")
        String name,

        @Schema(description = "지원자 데이터가 남아 있는지 (지원자 계정이 1명이라도 있으면 true). "
                + "보관 기간이 지나 모두 파기됐거나 아직 지원자가 없으면 false", example = "true")
        boolean hasApplicantData
) {
    public static RoundSummaryResponse of(Round round, boolean hasApplicantData) {
        return new RoundSummaryResponse(round.getId(), round.getName(), hasApplicantData);
    }
}
