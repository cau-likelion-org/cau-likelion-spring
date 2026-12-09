package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.ApplicationSource;
import com.example.cau_likelion_spring.recruitment.domain.EnrollmentStatus;
import com.example.cau_likelion_spring.recruitment.domain.Grade;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 백오피스 지원자 상세 조회 응답 (제출한 지원서 기준).
 * 학년·학적·지원 경로는 enum 값으로 내려주며, 화면 표시명은 지원서 1단계 선택지 조회 API의 label과 같다.
 */
@Schema(description = "백오피스 지원자 상세")
public record ApplicantDetailResponse(
        @Schema(description = "지원자 id", example = "1")
        Long applicantId,

        @Schema(description = "지원서 id (결과 입력 API에 쓰는 id)", example = "3")
        Long applicationId,

        @Schema(description = "제출 일시", example = "2027-03-05T14:30:00")
        LocalDateTime submittedAt,

        @Schema(description = "이름", example = "홍길동")
        String name,

        @Schema(description = "전화번호", example = "010-1234-5678")
        String phone,

        @Schema(description = "이메일", example = "applicant@cau.ac.kr")
        String email,

        @Schema(description = "학번", example = "20241234")
        String studentNumber,

        @Schema(description = "학과", example = "소프트웨어학부")
        String department,

        @Schema(description = "학년 (3월 기준)", example = "SECOND")
        Grade grade,

        @Schema(description = "이수 학기", example = "2")
        Integer semester,

        @Schema(description = "학적 (3월 기준)", example = "ENROLLED")
        EnrollmentStatus enrollment,

        @Schema(description = "지원 경로", example = "INSTAGRAM")
        ApplicationSource source,

        @Schema(description = "지원 파트 id", example = "2")
        Long roundPartId,

        @Schema(description = "지원 파트", example = "백엔드")
        String part,

        @Schema(description = "포탈 내정보수정 캡처 열람 URL (10분 동안 유효, 만료되면 상세를 다시 조회)")
        String capInfo,

        @Schema(description = "포탈 내정보수정 캡처 원본 파일명 (저장할 때도 이 이름으로 저장됨). 알 수 없으면 null", example = "포탈캡처.png")
        String capInfoFileName,

        @Schema(description = "포탈 내정보수정 캡처 파일 크기 (바이트). 크기를 저장하기 전에 제출된 지원서면 null", example = "245760")
        Long capInfoSize,

        @Schema(description = "지원자가 고른 면접 가능 시간 (날짜별 묶음, 일시 오름차순)")
        List<InterviewTimesByDateResponse> interviewTimes,

        @Schema(description = "지원 파트의 2단계 문항과 답변 (문항 노출 순)")
        List<AnswerDetail> answers
) {

    @Schema(description = "2단계 문항 하나와 지원자의 답변")
    public record AnswerDetail(
            @Schema(description = "문항 id", example = "10")
            Long questionId,

            @Schema(description = "문항 종류", example = "LONG_TEXT")
            QuestionType type,

            @Schema(description = "질문", example = "지원 동기를 적어주세요.")
            String question,

            @Schema(description = "질문 설명")
            String detail,

            @Schema(description = "필수 여부", example = "true")
            boolean required,

            @Schema(description = "답변 (장문은 글, 링크는 URL, 파일은 10분 동안 유효한 열람 URL). 객관식이거나 답하지 않았으면 null")
            String answer,

            @Schema(description = "파일 문항의 원본 파일명 (저장할 때도 이 이름으로 저장됨). 파일 문항이 아니거나 알 수 없으면 null", example = "홍길동_포트폴리오.pdf")
            String fileName,

            @Schema(description = "파일 문항의 파일 크기 (바이트). 파일 문항이 아니거나, 답하지 않았거나, 크기를 저장하기 전에 제출된 답변이면 null", example = "1048576")
            Long fileSize,

            @Schema(description = "객관식에서 고른 보기. 객관식이 아니거나 답하지 않았으면 빈 배열")
            List<SelectedOption> selectedOptions
    ) {
    }

    @Schema(description = "고른 객관식 보기")
    public record SelectedOption(
            @Schema(description = "보기 id", example = "21")
            Long id,

            @Schema(description = "보기 내용", example = "Spring")
            String label
    ) {
    }
}
