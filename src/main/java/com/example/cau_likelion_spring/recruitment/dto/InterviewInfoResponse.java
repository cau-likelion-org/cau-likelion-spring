package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.Result;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 백오피스 면접 정보 입력 화면용 서류 합격자 한 명 (고른 면접 가능 시간 + 확정 면접 일정) */
@Schema(description = "서류 합격자별 면접 정보")
public record InterviewInfoResponse(

        @Schema(description = "지원서 id (확정 면접 일정 입력 API 경로에 사용)", example = "1")
        Long applicationId,

        @Schema(description = "지원자 이름", example = "홍길동")
        String name,

        @Schema(description = "지원 파트", example = "백엔드")
        String part,

        @Schema(description = "지원자가 고른 면접 가능 시간 (날짜별 묶음, 지원자 상세의 interviewTimes와 같은 형태). 고르지 않았으면 빈 배열")
        List<InterviewTimesByDateResponse> interviewTimes,

        @Schema(description = "확정 면접 일시 (미입력이면 null)", example = "2027-03-14T15:30:00")
        LocalDateTime fixedInterviewDate,

        @Schema(description = "확정 면접 장소 (미입력이면 null)", example = "310관 728호")
        String fixedInterviewSpot
) {
    public static InterviewInfoResponse of(Result result, String name, List<InterviewTimesByDateResponse> interviewTimes) {
        return new InterviewInfoResponse(result.getApplication().getId(), name,
                result.getApplication().getRoundPart().getPart(), interviewTimes,
                result.getFixedInterviewDate(), result.getFixedInterviewSpot());
    }
}
