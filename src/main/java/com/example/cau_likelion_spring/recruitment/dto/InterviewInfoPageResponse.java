package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.global.dto.PageResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.springframework.data.domain.Pageable;

/**
 * 면접 정보 입력 화면의 페이지 응답.
 * 공통 페이지 응답(PageResponse)과 같은 필드에, 화면 상단에 보여 줄 면접 정보 미입력 인원을 더한다.
 * 미입력 인원은 현재 페이지가 아니라 서류 합격자 전체 기준이다.
 */
public record InterviewInfoPageResponse(

        @Schema(description = "현재 페이지의 면접 정보")
        List<InterviewInfoResponse> content,

        @Schema(description = "현재 페이지 번호 (1부터 시작)", example = "1")
        int page,

        @Schema(description = "한 페이지 항목 수", example = "4")
        int size,

        @Schema(description = "전체 서류 합격자 수", example = "18")
        long totalElements,

        @Schema(description = "전체 페이지 수", example = "5")
        int totalPages,

        @Schema(description = "다음 페이지가 있는지 여부", example = "true")
        boolean hasNext,

        @Schema(description = "확정 면접 일시나 장소를 아직 입력하지 않은 서류 합격자 수 (결과 공개 조건과 같은 기준: 일시·장소가 모두 있어야 입력)", example = "3")
        long notEnteredCount
) {

    public static InterviewInfoPageResponse of(List<InterviewInfoResponse> all, Pageable pageable) {
        PageResponse<InterviewInfoResponse> page = PageResponse.of(all, pageable);
        long notEnteredCount = all.stream()
                .filter(info -> info.fixedInterviewDate() == null || info.fixedInterviewSpot() == null)
                .count();
        return new InterviewInfoPageResponse(page.content(), page.page(), page.size(),
                page.totalElements(), page.totalPages(), page.hasNext(), notEnteredCount);
    }
}
