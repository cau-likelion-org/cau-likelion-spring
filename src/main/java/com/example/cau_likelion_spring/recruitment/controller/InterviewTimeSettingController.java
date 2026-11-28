package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.recruitment.dto.InterviewTimeSettingRequest;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimeSettingResponse;
import com.example.cau_likelion_spring.recruitment.service.InterviewTimeSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Recruitment Interview Time (Admin)", description = "리크루팅 면접 가능 시간 설정 API")
@RestController
@RequestMapping("/api/recruitment/interview-times/settings")
@RequiredArgsConstructor
public class InterviewTimeSettingController {

    private final InterviewTimeSettingService interviewTimeSettingService;

    @Operation(summary = "면접 가능 시간 설정 조회",
            description = "현재 회차의 면접 가능 기간·하루 시간 범위·선택 단위(시간)와 저장된 날짜×시간 격자를 반환합니다. "
                    + "설정 전이면 설정값은 null, slots는 빈 배열입니다. editable은 지금 수정할 수 있는지 여부입니다. "
                    + "ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping
    public ResponseEntity<InterviewTimeSettingResponse> getSetting() {
        return ResponseEntity.ok(interviewTimeSettingService.getSetting());
    }

    @Operation(summary = "면접 가능 시간 격자 미리보기",
            description = "설정값으로 지원자에게 보일 날짜×시간 격자를 계산해 반환합니다. 저장하지 않으므로 slots의 id는 null입니다. "
                    + "ableStartDate~ableEndDate의 매일 ableStartTime~ableEndTime을 앞에서부터 timeUnit(시간, 1·2·3) 단위로 나눕니다 "
                    + "(예: 10:00~18:00, 2 → 10-12, 12-14, 14-16, 16-18 / 3 → 10-13, 13-16, 16-18, 남는 시간은 짧은 마지막 칸). "
                    + "timeUnit이 1~3이 아니거나, 종료 시각이 시작 시각보다 빠르거나, 기간이 31일을 넘으면 400입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PostMapping("/preview")
    public ResponseEntity<InterviewTimeSettingResponse> preview(
            @Valid @RequestBody InterviewTimeSettingRequest request) {
        return ResponseEntity.ok(interviewTimeSettingService.preview(request));
    }

    @Operation(summary = "면접 가능 시간 설정 저장",
            description = "설정값을 저장하고 격자대로 면접 가능 시간을 새로 만듭니다 (기존 시간은 모두 교체). "
                    + "지원자는 이 시간들을 면접 가능 시간 조회 API로 받아 고릅니다. "
                    + "서류 접수가 시작됐거나 시간을 고른 지원자가 있으면 409입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PutMapping
    public ResponseEntity<InterviewTimeSettingResponse> saveSetting(
            @Valid @RequestBody InterviewTimeSettingRequest request) {
        return ResponseEntity.ok(interviewTimeSettingService.saveSetting(request));
    }
}
