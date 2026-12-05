package com.example.cau_likelion_spring.recruitment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 백오피스 2단계 문항 일괄 저장 요청 (파트 하나의 최종 문항 목록).
 * 화면에 보이는 최종 상태를 통째로 보내면 파트의 기존 문항을 모두 지우고 이 목록으로 교체한다.
 * 배열 순서 = 노출 순서. 빈 배열이면 파트의 문항을 모두 삭제한다.
 */
@Schema(description = "백오피스 2단계 문항 일괄 저장 요청 (파트의 최종 문항 목록)")
public record QuestionBulkSaveRequest(

        @Schema(description = "파트의 최종 문항 목록 (배열 순서 = 노출 순서, 빈 배열이면 전체 삭제)")
        @NotNull
        List<@NotNull @Valid QuestionSaveRequest> questions
) {
}
