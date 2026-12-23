package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 백오피스 지원자 목록·CSV 다운로드의 "결과" 필터 값 (서류·면접 결과를 하나의 필터로 묶음).
 * 단계 기준이라 서류 합격에는 최종 결과(합격·탈락)가 나온 지원자도 포함된다
 * (서류 결과 안내 메일 명단을 그대로 뽑을 수 있게).
 * 미입력은 결과 입력 화면에서 아직 입력하지 않은 지원자만 걸러 보기 위한 값이다.
 * 서류 미입력에는 지원서를 내지 않은 계정도 해당하므로, 제출 상태 필터와 함께 쓴다.
 */
@Getter
@RequiredArgsConstructor
public enum ApplicantResultFilter {
    DOCUMENT_FAIL("서류 탈락"),
    DOCUMENT_PASS("서류 합격"),
    FINAL_FAIL("최종 탈락"),
    FINAL_PASS("최종 합격"),
    DOCUMENT_NOT_ENTERED("서류 결과 미입력"),
    FINAL_NOT_ENTERED("면접 결과 미입력");

    private final String label;

    public boolean matches(ApplicationResult documentResult, ApplicationResult finalResult) {
        return switch (this) {
            case DOCUMENT_FAIL -> documentResult == ApplicationResult.FAIL;
            case DOCUMENT_PASS -> documentResult == ApplicationResult.PASS;
            case FINAL_FAIL -> finalResult == ApplicationResult.FAIL;
            case FINAL_PASS -> finalResult == ApplicationResult.PASS;
            case DOCUMENT_NOT_ENTERED -> documentResult == null;
            case FINAL_NOT_ENTERED -> documentResult == ApplicationResult.PASS && finalResult == null;
        };
    }
}
