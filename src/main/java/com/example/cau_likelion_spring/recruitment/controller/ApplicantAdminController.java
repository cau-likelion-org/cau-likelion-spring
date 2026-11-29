package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
import com.example.cau_likelion_spring.recruitment.service.ApplicantAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Recruitment Applicant (Admin)", description = "리크루팅 지원자 관리 API (백오피스)")
@RestController
@RequestMapping("/api/recruitment/applicants")
@RequiredArgsConstructor
public class ApplicantAdminController {

    private final ApplicantAdminService applicantAdminService;

    @Operation(summary = "전체 지원자 조회 (백오피스)",
            description = "현재 회차에 가입한 지원자 전체를 가입 순으로 반환합니다 (지원서를 아직 내지 않은 계정 포함). "
                    + "이름·학번·학과·파트·이메일·전화번호·제출 상태·서류 결과·면접 결과를 함께 내려줍니다. "
                    + "제출 상태는 IN_PROGRESS(작성 중: 본인 확인 후 접수 마감 전까지 미제출, 제출 독려 대상), "
                    + "NOT_SUBMITTED(미제출: 마감 후에도 미제출), SUBMITTED(정상 제출), LATE_SUBMITTED(지각 제출: 마감 후 제출)입니다. "
                    + "작성 중·미제출 지원자는 이름·이메일·전화번호만 있고 applicationId·학번·학과·파트·제출 일시가 null입니다. "
                    + "결과는 입력 전이면 null입니다. "
                    + "ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping
    public ResponseEntity<List<ApplicantSummaryResponse>> getApplicants() {
        return ResponseEntity.ok(applicantAdminService.getApplicants());
    }
}
