package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.RecruitmentFileType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 지원자 파일 업로드 출입증(presigned URL) 발급 요청 */
@Getter
@NoArgsConstructor
@Schema(description = "파일 업로드 주소 발급 요청")
public class UploadUrlRequest {

    @Schema(description = "파일 종류 (CAPTURE: 포탈 캡처 jpg·jpeg·png 5MB, PORTFOLIO: 포트폴리오 pdf 30MB)", example = "PORTFOLIO")
    @NotNull
    private RecruitmentFileType type;

    @Schema(description = "원본 파일명 (확장자 검사용)", example = "포트폴리오.pdf")
    @NotBlank
    @Size(max = 255)
    private String fileName;

    @Schema(description = "파일 형식 (Content-Type). S3에 올릴 때 이 값을 Content-Type 헤더로 그대로 보내야 한다", example = "application/pdf")
    @NotBlank
    private String contentType;

    @Schema(description = "파일 크기 (byte)", example = "25000000")
    @NotNull
    @Positive
    private Long size;
}
