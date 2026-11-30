package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;

/**
 * 백오피스 지원자 목록의 결과 필터 값.
 * 결과 값(PASS/FAIL/HOLD)에 더해 아직 입력하지 않은 지원자를 고를 수 있도록 NOT_ENTERED를 둔다.
 */
public enum ApplicantResultFilter {
    PASS,
    FAIL,
    HOLD,
    NOT_ENTERED;

    public boolean matches(ApplicationResult result) {
        return switch (this) {
            case PASS -> result == ApplicationResult.PASS;
            case FAIL -> result == ApplicationResult.FAIL;
            case HOLD -> result == ApplicationResult.HOLD;
            case NOT_ENTERED -> result == null;
        };
    }
}
