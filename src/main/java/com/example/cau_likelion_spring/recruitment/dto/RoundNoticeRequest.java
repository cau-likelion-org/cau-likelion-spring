package com.example.cau_likelion_spring.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 모집공고 등록/수정 요청 - 일정과 FAQ 목록을 한 번에 저장한다.
 * 수정 시에도 항상 전체를 덮어쓴다 (PUT 방식, FAQ 목록도 통째로 교체).
 *
 * 서류접수 시작·마감은 항상 필수다.
 * 서류 결과발표·면접·최종 결과발표·OT는 항목마다 노출 토글(is...Visible)이 있고,
 * 토글이 켜져 있으면 날짜가 필수, 꺼져 있으면 날짜 없이도 저장된다 (보낸 날짜는 그대로 저장해 다시 켤 때 쓸 수 있다).
 * 입력된 날짜끼리는 서류접수 시작 < 마감 < 서류 결과발표 < 면접 시작 < 면접 종료 < 최종 결과발표 < OT 순서여야 한다.
 * FAQ는 최소 1개 있어야 한다.
 *
 * 토글은 JSON에서 is...Visible 이름을 쓴다. 레코드 컴포넌트를 is로 시작하게 지으면 Jackson이 boolean 접근자로 보고
 * 이름을 바꿀 수 있어, 컴포넌트는 ...Visible로 두고 JSON 이름은 @JsonProperty로 고정한다.
 */
@Schema(description = "모집공고 등록/수정 요청 (일정 + 항목별 노출 여부 + FAQ)")
public record RoundNoticeRequest(

        @Schema(description = "서류접수 시작일시 (필수)", example = "2027-03-02T10:00:00")
        @NotNull LocalDateTime startDate,

        @Schema(description = "서류접수 마감일시 (필수)", example = "2027-03-09T23:59:00")
        @NotNull LocalDateTime deadLine,

        @Schema(description = "서류 결과발표 일정 노출 여부", example = "true")
        @JsonProperty("isDocumentResultVisible")
        @NotNull Boolean documentResultVisible,

        @Schema(description = "서류 결과발표 일시 (노출 시 필수)", example = "2027-03-12T18:00:00")
        LocalDateTime documentResultDate,

        @Schema(description = "면접 일정 노출 여부", example = "true")
        @JsonProperty("isInterviewVisible")
        @NotNull Boolean interviewVisible,

        @Schema(description = "면접 시작일시 (노출 시 필수)", example = "2027-03-14T10:00:00")
        LocalDateTime interviewStartDate,

        @Schema(description = "면접 종료일시 (노출 시 필수)", example = "2027-03-16T18:00:00")
        LocalDateTime interviewDeadLine,

        @Schema(description = "최종 결과발표 일정 노출 여부", example = "true")
        @JsonProperty("isFinalResultVisible")
        @NotNull Boolean finalResultVisible,

        @Schema(description = "최종 결과발표 일시 (공고 안내용, 노출 시 필수. 실제 공개는 최종 결과 공개 예약 API)", example = "2027-03-18T18:00:00")
        LocalDateTime finalResultAnnounceDate,

        @Schema(description = "OT 일정 노출 여부", example = "false")
        @JsonProperty("isOtVisible")
        @NotNull Boolean otVisible,

        @Schema(description = "OT 일시 (노출 시 필수)", example = "2027-03-20T14:00:00")
        LocalDateTime otDate,

        @Schema(description = "FAQ 목록 (배열 순서 = 노출 순서, 최소 1개)")
        @NotEmpty(message = "FAQ는 최소 1개 이상 있어야 합니다.")
        List<@Valid @NotNull FaqItem> faqs
) {
    public record FaqItem(

            @Schema(description = "질문", example = "비전공자도 지원할 수 있나요?")
            @NotBlank @Size(max = 1000) String question,

            @Schema(description = "답변", example = "네, 전공과 무관하게 지원할 수 있습니다.")
            @NotBlank @Size(max = 1000) String answer
    ) {
    }
}
