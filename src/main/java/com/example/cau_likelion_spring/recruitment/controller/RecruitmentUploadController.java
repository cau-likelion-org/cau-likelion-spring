package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.recruitment.dto.UploadUrlRequest;
import com.example.cau_likelion_spring.recruitment.dto.UploadUrlResponse;
import com.example.cau_likelion_spring.recruitment.service.ApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Recruitment Upload", description = "리크루팅 지원자 파일 업로드 API (S3 presigned)")
@RestController
@RequestMapping("/api/recruitment/uploads")
@RequiredArgsConstructor
public class RecruitmentUploadController {

    private final ApplicationService applicationService;

    @Operation(summary = "파일 업로드 주소 발급",
            description = "포탈 캡처(CAPTURE: jpg·jpeg·png, 5MB)나 포트폴리오(PORTFOLIO: pdf, 30MB)를 올릴 5분짜리 주소를 발급합니다. "
                    + "프론트는 응답의 uploadUrl로 파일을 PUT 하고(Content-Type 헤더는 응답의 contentType 그대로), "
                    + "지원서 제출 때 응답의 key를 보냅니다. 서버는 파일을 직접 받지 않습니다. "
                    + "지금 제출할 수 있는 지원자만 발급되며(이미 제출했거나 접수 기간이 아니면 거절), 지원자 토큰이 필요합니다.")
    @PostMapping("/presign")
    public ResponseEntity<UploadUrlResponse> createUploadUrl(@AuthenticationPrincipal Long applicantId,
                                                             @Valid @RequestBody UploadUrlRequest request) {
        return ResponseEntity.ok(applicationService.createUploadUrl(applicantId, request));
    }
}
