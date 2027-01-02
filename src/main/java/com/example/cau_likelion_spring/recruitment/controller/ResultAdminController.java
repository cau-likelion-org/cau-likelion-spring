package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.global.util.PageRequests;
import com.example.cau_likelion_spring.recruitment.dto.DocumentResultRequest;
import com.example.cau_likelion_spring.recruitment.dto.DocumentResultResponse;
import com.example.cau_likelion_spring.recruitment.dto.FinalResultRequest;
import com.example.cau_likelion_spring.recruitment.dto.FinalResultResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewInfoPageResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleRequest;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleResponse;
import com.example.cau_likelion_spring.recruitment.service.ResultAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Recruitment Result (Admin)", description = "리크루팅 전형 결과 입력 API")
@RestController
@RequestMapping("/api/recruitment/results")
@RequiredArgsConstructor
public class ResultAdminController {

    private final ResultAdminService resultAdminService;

    @Operation(summary = "서류 결과 입력 (백오피스)",
            description = "현재 회차에 제출된 지원서의 서류 결과를 합격(PASS)/불합격(FAIL)로 저장합니다. "
                    + "체크박스 일괄 변경은 여러 id, 행별 개별 변경은 id 하나를 보내면 됩니다. 기존 결과는 덮어씁니다(이력 미보관). "
                    + "id가 중복되면 400, 현재 회차에 제출된 지원서가 아닌 id가 있으면 404이며 이때는 아무것도 저장되지 않습니다. 서류 결과 공개 예약 중이거나 최종 결과 공개 예약 중이면 409입니다. "
                    + "불합격으로 저장하면 그 지원서의 면접 결과와 확정 면접 일시·장소도 함께 비워집니다 "
                    + "(다시 합격으로 바꾸면 면접 정보를 새로 입력해야 합니다. 지원자가 고른 면접 가능 시간은 그대로 남습니다). "
                    + "응답은 요청한 순서대로 지원서별 저장된 결과입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PatchMapping("/document")
    public ResponseEntity<List<DocumentResultResponse>> updateDocumentResults(
            @Valid @RequestBody DocumentResultRequest request) {
        return ResponseEntity.ok(resultAdminService.updateDocumentResults(request));
    }

    @Operation(summary = "면접 결과 입력 (백오피스)",
            description = "현재 회차 서류 합격자의 면접(최종) 결과를 합격(PASS)/불합격(FAIL)로 저장합니다. "
                    + "체크박스 일괄 변경은 여러 id, 행별 개별 변경은 id 하나를 보내면 됩니다. 기존 결과는 덮어씁니다(이력 미보관). "
                    + "id가 중복되면 400, 현재 회차에 제출된 지원서가 아닌 id가 있으면 404, 서류 합격자가 아닌 id가 있으면 400, 최종 결과 공개 예약 중이면 409이며 "
                    + "이때는 아무것도 저장되지 않습니다. 응답은 요청한 순서대로 지원서별 저장된 결과입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PatchMapping("/final")
    public ResponseEntity<List<FinalResultResponse>> updateFinalResults(
            @Valid @RequestBody FinalResultRequest request) {
        return ResponseEntity.ok(resultAdminService.updateFinalResults(request));
    }

    @Operation(summary = "면접 정보 조회 (백오피스)",
            description = "면접 정보 입력 화면용으로 서류 합격자(서류 결과 PASS)의 면접 정보를 page·size로 나눠 반환합니다 (기본 1페이지, 4개). "
                    + "지원서별로 지원자가 고른 면접 가능 시간(지원자 상세의 interviewTimes와 같은 형태, 고르지 않았으면 빈 배열)과 "
                    + "지원자 이름·지원 파트와 확정 면접 일시·장소(미입력이면 null)를 담습니다. 순서는 지원자 목록과 같은 제출 일시 최신순입니다. "
                    + "notEnteredCount는 확정 면접 일시나 장소를 아직 입력하지 않은 서류 합격자 수입니다 "
                    + "(전체 기준, 결과 공개 조건과 같게 일시·장소가 모두 있어야 입력으로 셉니다). "
                    + "서류 합격자가 없으면 content가 빈 배열입니다. roundId를 생략하면 현재 회차이고, 지난 회차는 조회만 할 수 있습니다. "
                    + "없는 roundId면 404입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping("/interview")
    public ResponseEntity<InterviewInfoPageResponse> getInterviewInfos(
            @Parameter(description = "모집 회차 id (회차 목록 조회 API의 id, 생략하면 현재 회차)")
            @RequestParam(required = false) Long roundId,
            @Parameter(description = "페이지 번호 (1부터)") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "한 페이지 항목 수 (최대 100)") @RequestParam(defaultValue = "4") int size) {
        return ResponseEntity.ok(InterviewInfoPageResponse.of(resultAdminService.getInterviewInfos(roundId), PageRequests.of(page, size)));
    }

    @Operation(summary = "확정 면접 일정 입력 (백오피스)",
            description = "지원자 한 명의 확정 면접 일시(필수)와 장소(선택)를 저장합니다. 기존 값은 덮어쓰며, 장소를 비워 보내면 지워집니다. "
                    + "저장은 항상 되며, 확인이 필요하면 응답 warnings에 경고를 담습니다: "
                    + "OUT_OF_AVAILABLE_TIME(지원자가 고른 면접 가능 시간 칸 밖. 칸은 시작~시작 + 선택 단위(slotHours)이며 끝 시각은 포함하지 않음), DUPLICATE_SCHEDULE(같은 일시에 다른 지원자 배정). "
                    + "현재 회차에 제출된 지원서가 아니면 404, 서류 결과가 합격(PASS)이 아니면 400, 서류 결과 공개 예약 중이면 409입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PutMapping("/{applicationId}/interview")
    public ResponseEntity<InterviewScheduleResponse> updateInterviewSchedule(
            @Parameter(description = "지원서 id") @PathVariable Long applicationId,
            @Valid @RequestBody InterviewScheduleRequest request) {
        return ResponseEntity.ok(resultAdminService.updateInterviewSchedule(applicationId, request));
    }
}
