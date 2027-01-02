package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.recruitment.dto.RoundNoticeRequest;
import com.example.cau_likelion_spring.recruitment.dto.RoundNoticeResponse;
import com.example.cau_likelion_spring.recruitment.service.RoundNoticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Recruitment Notice", description = "리크루팅 모집공고(회차 일정 + FAQ) API")
@RestController
@RequestMapping("/api/recruitment/rounds")
@RequiredArgsConstructor
public class RoundNoticeController {

    private final RoundNoticeService roundNoticeService;

    @Operation(summary = "모집공고 등록",
            description = "현재 회차(기수 생성 시 자동으로 만들어진 회차)에 일정(서류접수 시작·마감, 서류 결과발표, 면접 시작·종료, 최종 결과발표, OT)과 "
                    + "FAQ 목록을 한 번에 저장합니다. 회차가 없으면(기수 생성 전) 404, 이미 등록됐으면 409(수정은 PUT)입니다. "
                    + "서류접수 시작·마감은 필수이고, 서류 결과발표·면접·최종 결과발표·OT는 항목별 노출 토글"
                    + "(documentResultVisible, interviewVisible, finalResultVisible, otVisible)이 켜져 있을 때만 날짜가 필수입니다"
                    + "(꺼져 있으면 날짜 없이 저장). 입력된 날짜끼리는 시작 < 마감 < 서류 결과발표 < 면접 시작 < 면접 종료 < 최종 결과발표 < OT 순서여야 하고, "
                    + "FAQ는 최소 1개 있어야 합니다(아니면 400, 아무것도 저장되지 않음). FAQ 배열 순서가 노출 순서입니다. "
                    + "ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PostMapping
    public ResponseEntity<RoundNoticeResponse> createNotice(@Valid @RequestBody RoundNoticeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roundNoticeService.createNotice(request));
    }

    @Operation(summary = "현재 모집공고 조회",
            description = "현재 회차(가장 최근에 만든 회차)의 모집공고 일정, 항목별 노출 여부(...Visible), FAQ(노출 순서대로)를 반환합니다. "
                    + "지원자 화면은 노출 여부가 true인 항목만 보여주면 되고, 꺼진 항목의 날짜는 null일 수 있습니다. "
                    + "결과 확인 종료일(resultCheckEndAt)은 최종 결과 공개 예약 때 정해지며 예약 전이면 null입니다 "
                    + "(이 시각이 지나면 [최종 결과 확인하기] → [다음 기수 모집 알림받기]로 전환). "
                    + "로그인 없이 조회할 수 있습니다. 회차가 없으면 404입니다.")
    @GetMapping("/current")
    public ResponseEntity<RoundNoticeResponse> getCurrentNotice() {
        return ResponseEntity.ok(roundNoticeService.getCurrentNotice());
    }

    @Operation(summary = "최근 모집공고 조회 (지원하기 페이지용)",
            description = "공고가 등록된 가장 최근 회차의 모집공고 일정과 FAQ(노출 순서대로)를 반환합니다. "
                    + "새 기수 회차가 만들어졌지만 공고가 아직 등록되지 않았으면 이전 기수 공고를 current=false로 반환합니다 "
                    + "(이때 모집 상태는 '모집 전'으로 처리). "
                    + "서류·최종 결과의 실제 공개 일시(documentResultPublishAt, finalResultPublishAt)는 결과 공개 예약 때 정해지며 "
                    + "예약 전이면 null입니다 (공고 안내용 documentResultAt, finalResultAt과 다를 수 있음). "
                    + "로그인 없이 조회할 수 있습니다. 공고가 한 번도 등록되지 않았으면 404입니다.")
    @GetMapping("/latest-notice")
    public ResponseEntity<RoundNoticeResponse> getLatestNotice() {
        return ResponseEntity.ok(roundNoticeService.getLatestNotice());
    }

    @Operation(summary = "모집공고 수정",
            description = "일정과 FAQ 목록을 한 번에 덮어씁니다 (부분 수정 아님). FAQ는 보낸 목록으로 통째로 교체되며 id가 새로 발급됩니다. "
                    + "검증은 등록과 같고, 실패하면 아무것도 저장되지 않습니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PutMapping("/{roundId}")
    public ResponseEntity<RoundNoticeResponse> updateNotice(
            @Parameter(description = "모집 회차 id") @PathVariable Long roundId,
            @Valid @RequestBody RoundNoticeRequest request) {
        return ResponseEntity.ok(roundNoticeService.updateNotice(roundId, request));
    }
}
