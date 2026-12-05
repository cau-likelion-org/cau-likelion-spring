package com.example.cau_likelion_spring.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 0단계 지원 상태 조회 요청. 대상 이메일은 인증 완료 토큰에 담긴 값을 쓴다 */
@Getter
@NoArgsConstructor
public class ApplicantStatusRequest {

    /** 인증번호 확인 API가 돌려준 인증 완료 토큰 (용도 SIGNUP) */
    @NotBlank
    private String verificationToken;
}
