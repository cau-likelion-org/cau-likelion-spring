package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.recruitment.dto.RoundSummaryResponse;
import com.example.cau_likelion_spring.recruitment.service.RoundQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Recruitment Round", description = "리크루팅 회차 조회 API")
@RestController
@RequestMapping("/api/recruitment/rounds")
@RequiredArgsConstructor
public class RoundQueryController {

    private final RoundQueryService roundQueryService;

    @Operation(summary = "회차 목록 조회",
            description = "전체 모집 회차를 최근에 만든 회차 먼저 반환합니다 (대시보드·지원자 관리 회차 선택용). "
                    + "hasApplicantData는 지원자 데이터가 남아 있는지입니다(지원자 계정이 1명이라도 있으면 true). "
                    + "보관 기간이 지나 모두 파기된 회차는 false라 지원자 관리 회차 토글에서 숨기면 되고, "
                    + "대시보드는 파기 후에도 통계 스냅샷을 볼 수 있으므로 전체 회차를 그대로 쓰면 됩니다. "
                    + "아직 지원자가 없는 현재 회차(목록 첫 항목)도 false이니 필요하면 따로 노출해주세요. "
                    + "회차가 없으면 빈 배열입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping
    public ResponseEntity<List<RoundSummaryResponse>> getRounds() {
        return ResponseEntity.ok(roundQueryService.getRounds());
    }
}
