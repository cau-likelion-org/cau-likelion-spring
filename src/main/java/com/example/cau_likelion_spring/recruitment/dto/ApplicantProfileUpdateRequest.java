package com.example.cau_likelion_spring.recruitment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 백오피스 지원자 정보 수정 요청 (이름·전화번호·이메일만, 세 값 모두 덮어쓴다).
 * 형식은 지원자 계정 생성(ApplicantSignupRequest)과 같다.
 */
@Schema(description = "백오피스 지원자 정보 수정 요청")
public record ApplicantProfileUpdateRequest(
        @Schema(description = "이름 (10자 이하)", example = "홍길동")
        @NotBlank @Size(max = 10) String name,

        @Schema(description = "전화번호 (하이픈 없이 숫자 10~11자리)", example = "01012345678")
        @NotBlank
        @Pattern(regexp = "^01\\d{8,9}$", message = "전화번호는 하이픈 없이 숫자 10~11자리여야 합니다.")
        String phone,

        @Schema(description = "이메일 (로그인에 쓰는 이메일도 함께 바뀜, 소문자로 저장)", example = "applicant@cau.ac.kr")
        @NotBlank @Email @Size(max = 100) String email
) {
}
