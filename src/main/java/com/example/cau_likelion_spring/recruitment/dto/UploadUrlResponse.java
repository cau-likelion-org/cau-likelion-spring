package com.example.cau_likelion_spring.recruitment.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 지원자 파일 업로드 출입증(presigned URL) 발급 응답 */
@Schema(description = "파일 업로드 주소 발급 응답")
public record UploadUrlResponse(

        @Schema(description = "파일 키. 업로드 후 지원서 제출 때 이 값을 보낸다", example = "recruitment/tmp/14/123/0f8c...pdf")
        String key,

        @Schema(description = "업로드 주소. 이 주소로 파일을 PUT 한다 (서버를 거치지 않고 S3에 바로 올라감)")
        String uploadUrl,

        @Schema(description = "PUT 할 때 보낼 Content-Type 헤더 값 (다르면 S3가 거절)", example = "application/pdf")
        String contentType,

        @Schema(description = "업로드 주소 만료 시각", example = "2026-11-29T15:05:00")
        LocalDateTime expiresAt
) {
}
