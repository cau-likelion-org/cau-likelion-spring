package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.FAQ;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 모집공고 응답 (일정 + 항목별 노출 여부 + FAQ).
 * 노출 여부와 저장된 날짜를 함께 내려준다 (관리자 수정 화면은 꺼진 항목의 날짜도 필요하므로 숨기지 않는다).
 * 지원자 화면은 is...Visible이 true인 항목만 보여주면 된다. 꺼진 항목은 날짜가 null일 수 있다.
 */
@Schema(description = "모집공고 응답 (일정 + 항목별 노출 여부 + FAQ)")
public record RoundNoticeResponse(
        @Schema(description = "모집 회차 id (수정 API 경로에 사용)")
        Long roundId,

        @Schema(description = "회차명 (기수)", example = "14기")
        String roundName,

        @Schema(description = "지금 모집 중인 회차(현재 회차)의 공고인지. "
                + "false면 새 기수 공고가 등록되기 전이라 이전 기수 공고를 보여주는 것이므로, 모집 상태는 '모집 전'으로 처리한다",
                example = "true")
        boolean current,

        @Schema(description = "모집 기수 번호 (회차에 연결된 기수, 없으면 null)", example = "15")
        Integer generation,
        @Schema(description = "서류접수 시작일시")
        LocalDateTime startDate,
        @Schema(description = "서류접수 마감일시")
        LocalDateTime deadLine,
        @Schema(description = "서류 결과발표 일정 노출 여부")
        @JsonProperty("isDocumentResultVisible")
        boolean documentResultVisible,
        @Schema(description = "서류 결과발표 일시 (노출하지 않으면 null일 수 있음)")
        LocalDateTime documentResultDate,
        @Schema(description = "면접 일정 노출 여부")
        @JsonProperty("isInterviewVisible")
        boolean interviewVisible,
        @Schema(description = "면접 시작일시 (노출하지 않으면 null일 수 있음)")
        LocalDateTime interviewStartDate,
        @Schema(description = "면접 종료일시 (노출하지 않으면 null일 수 있음)")
        LocalDateTime interviewDeadLine,
        @Schema(description = "최종 결과발표 일정 노출 여부")
        @JsonProperty("isFinalResultVisible")
        boolean finalResultVisible,
        @Schema(description = "최종 결과발표 일시 (공고 안내용, 노출하지 않으면 null일 수 있음)")
        LocalDateTime finalResultAnnounceDate,
        @Schema(description = "결과 확인 종료일시 (최종 결과 공개 예약 때 설정, 예약 전이면 null). "
                + "이 시각이 지나면 지원하기 페이지의 [최종 결과 확인하기] 버튼을 [다음 기수 모집 알림받기]로 바꾼다")
        LocalDateTime resultCheckDeadLine,
        @Schema(description = "OT 일정 노출 여부")
        @JsonProperty("isOtVisible")
        boolean otVisible,
        @Schema(description = "OT 일시 (노출하지 않으면 null일 수 있음)")
        LocalDateTime otDate,
        @Schema(description = "FAQ 목록 (노출 순서대로)")
        List<RoundFaqResponse> faqs
) {
    /** faqs는 노출 순서대로 정렬된 상태로 넘겨야 한다 */
    public static RoundNoticeResponse of(Round round, List<FAQ> faqs, boolean current) {
        return new RoundNoticeResponse(
                round.getId(),
                round.getName(),
                current,
                round.getGeneration() == null ? null : round.getGeneration().getNumber(),
                round.getStartDate(),
                round.getDeadLine(),
                round.isDocumentResultVisible(),
                round.getDocumentResultDate(),
                round.isInterviewVisible(),
                round.getInterviewStartDate(),
                round.getInterviewDeadLine(),
                round.isFinalResultVisible(),
                round.getFinalResultAnnounceDate(),
                round.getResultCheckDeadLine(),
                round.isOtVisible(),
                round.getOtDate(),
                faqs.stream().map(RoundFaqResponse::from).toList()
        );
    }
}
