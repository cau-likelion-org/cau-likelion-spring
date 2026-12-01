package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.ApplicantSubmitStatus;

import java.util.List;
import java.util.function.Predicate;

/**
 * 백오피스 지원자 목록 필터·검색 조건 (쿼리 파라미터).
 * 비어 있는 조건은 거르지 않는다. 한 조건 안의 여러 값은 하나라도 맞으면 통과(OR),
 * 서로 다른 조건끼리는 모두 맞아야 통과(AND)한다.
 * keyword는 이름 또는 학번에 포함되면 통과한다 (대소문자·앞뒤 공백 무시, 미제출 지원자는 학번이 없어 이름으로만 찾음).
 */
public record ApplicantSearchCondition(
        List<ApplicantSubmitStatus> submitStatuses,
        List<Long> roundPartIds,
        List<ApplicantResultFilter> documentResults,
        List<ApplicantResultFilter> finalResults,
        String keyword
) {

    public boolean matches(ApplicantSummaryResponse applicant) {
        return anyOf(submitStatuses, status -> status == applicant.submitStatus())
                && anyOf(roundPartIds, roundPartId -> roundPartId.equals(applicant.roundPartId()))
                && anyOf(documentResults, filter -> filter.matches(applicant.documentResult()))
                && anyOf(finalResults, filter -> filter.matches(applicant.finalResult()))
                && matchesKeyword(applicant);
    }

    private static <T> boolean anyOf(List<T> values, Predicate<T> matcher) {
        return values == null || values.isEmpty() || values.stream().anyMatch(matcher);
    }

    private boolean matchesKeyword(ApplicantSummaryResponse applicant) {
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        String normalized = keyword.strip().toLowerCase();
        return contains(applicant.name(), normalized) || contains(applicant.studentNumber(), normalized);
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase().contains(keyword);
    }
}
