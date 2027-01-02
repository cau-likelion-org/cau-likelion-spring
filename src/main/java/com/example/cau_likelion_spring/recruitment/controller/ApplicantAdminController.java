package com.example.cau_likelion_spring.recruitment.controller;

import com.example.cau_likelion_spring.global.dto.PageResponse;
import com.example.cau_likelion_spring.global.util.PageRequests;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantSubmitStatus;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantDetailResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantProfileResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantProfileUpdateRequest;

import com.example.cau_likelion_spring.recruitment.dto.ApplicantResultFilter;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSearchCondition;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
import com.example.cau_likelion_spring.recruitment.service.ApplicantAdminService;
import com.example.cau_likelion_spring.recruitment.service.ApplicantCsvExportService;
import com.example.cau_likelion_spring.recruitment.service.ApplicantCsvExportService.CsvFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Tag(name = "Recruitment Applicant (Admin)", description = "리크루팅 지원자 관리 API (백오피스)")
@RestController
@RequestMapping("/api/recruitment/applicants")
@RequiredArgsConstructor
public class ApplicantAdminController {

    private final ApplicantAdminService applicantAdminService;
    private final ApplicantCsvExportService applicantCsvExportService;

    @Operation(summary = "전체 지원자 조회 (백오피스)",
            description = "회차에 가입한 지원자 전체를 반환합니다 (지원서를 아직 내지 않은 계정 포함). "
                    + "순서는 제출한 지원자(지각 제출 포함)를 제출 일시 최신순으로 먼저, 제출하지 않은 계정(작성 중·미제출)을 그 아래 가입 최신순입니다. "
                    + "roundId를 생략하면 현재 회차이고, 지난 회차 id를 넣으면 그 회차 지원자를 조회합니다(없는 회차면 404). "
                    + "지난 회차는 보관 기간이 지난 지원자가 파기되어 있을 수 있습니다"
                    + "(불합격자·미제출자는 최종 결과 공개 일시 + 3개월, 합격자는 활동 연도 12월 31일까지 보관). "
                    + "이름·학번·학과·파트·이메일·전화번호·제출 상태·서류 결과·면접 결과를 함께 내려줍니다. "
                    + "제출 상태는 IN_PROGRESS(작성 중: 본인 확인 후 접수 마감 전까지 미제출, 제출 독려 대상), "
                    + "NOT_SUBMITTED(미제출: 마감 후에도 미제출), SUBMITTED(정상 제출), LATE_SUBMITTED(지각 제출: 마감 후 제출)입니다. "
                    + "작성 중·미제출 지원자는 이름·이메일·전화번호만 있고 applicationId·학번·학과·파트·제출 일시가 null입니다. "
                    + "결과는 입력 전이면 null입니다. "
                    + "필터·검색은 모두 선택이며, 한 파라미터에 쉼표로 여러 값을 넣으면 하나라도 맞으면 통과(OR), "
                    + "파라미터끼리는 모두 맞아야 통과(AND)합니다. "
                    + "결과 필터(result)는 서류 탈락·서류 합격·최종 탈락·최종 합격·서류 결과 미입력·면접 결과 미입력 6가지이고, "
                    + "서류 합격에는 최종 결과가 나온 지원자도 포함됩니다. 면접 결과 미입력은 서류 합격자 중 면접 결과가 없는 지원자이고, "
                    + "서류 결과 미입력에는 지원서를 내지 않은 계정도 해당하므로 결과 입력 화면에서는 submitStatus=SUBMITTED,LATE_SUBMITTED와 함께 씁니다. "
                    + "예) ?submitStatus=SUBMITTED,LATE_SUBMITTED&roundPartId=2&result=DOCUMENT_PASS&keyword=홍길 "
                    + "필터를 적용한 결과를 page·size로 나눠 응답합니다 (기본 1페이지, 10개). "
                    + "ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping
    public ResponseEntity<PageResponse<ApplicantSummaryResponse>> getApplicants(
            @Parameter(description = "제출 상태 (IN_PROGRESS, NOT_SUBMITTED, SUBMITTED, LATE_SUBMITTED)")
            @RequestParam(name = "submitStatus", required = false) List<ApplicantSubmitStatus> submitStatuses,
            @Parameter(description = "지원 파트 id (파트·정원 조회 API의 roundPartId)")
            @RequestParam(name = "roundPartId", required = false) List<Long> roundPartIds,
            @Parameter(description = "결과 (DOCUMENT_FAIL=서류 탈락, DOCUMENT_PASS=서류 합격(최종 결과가 나온 지원자 포함), "
                    + "FINAL_FAIL=최종 탈락, FINAL_PASS=최종 합격, DOCUMENT_NOT_ENTERED=서류 결과 미입력, "
                    + "FINAL_NOT_ENTERED=면접 결과 미입력(서류 합격자 중))")
            @RequestParam(name = "result", required = false) List<ApplicantResultFilter> results,
            @Parameter(description = "이름 또는 학번 검색어 (포함 검색)")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "모집 회차 id (회차 목록 조회 API의 id, 생략하면 현재 회차)") @RequestParam(required = false) Long roundId,
            @Parameter(description = "페이지 번호 (1부터)") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "한 페이지 항목 수 (최대 100)") @RequestParam(defaultValue = "10") int size) {
        ApplicantSearchCondition condition = new ApplicantSearchCondition(
                submitStatuses, roundPartIds, results, keyword);
        // 제출 상태를 조회 시점에 계산해 필터하므로, 전체를 필터한 뒤 요청한 페이지만 잘라 응답한다
        return ResponseEntity.ok(PageResponse.of(applicantAdminService.getApplicants(condition, roundId),
                PageRequests.of(page, size)));
    }

    @Operation(summary = "지원서 CSV 다운로드 (백오피스)",
            description = "지원서를 낸 지원자(정상 제출·지각 제출)의 지원서 전체를 CSV 파일로 내려줍니다 (평가용 노션 이관). "
                    + "필터·검색 파라미터와 roundId는 전체 지원자 조회 API와 같고, 목록 필터를 건 상태 그대로 해당 지원자만 받을 수 있습니다 "
                    + "(작성 중·미제출 지원자는 지원서가 없어 제외). 파일 1개, 지원자 1명 = 1행, 첫 행은 열 이름이며 행 순서는 목록과 같습니다. "
                    + "열: 이름·전화번호·이메일·학번·학과·학년·이수 학기·학적·지원 경로·지원 파트·포탈 캡처 파일(S3 키)·제출 일시·제출 상태·"
                    + "면접 가능 시간·확정 면접 일시·확정 면접 장소·서류 결과·면접 결과, 이어서 2단계 문항 열. "
                    + "2단계 문항 열은 roundPartId 필터가 있으면 그 파트들, 없으면 전체 파트의 문항이며 \"[파트] 질문\" 형식이고, "
                    + "다른 파트 문항 칸은 빈칸입니다. 객관식은 보기 내용, 파일 문항은 파일의 S3 키입니다(열람 링크 아님). "
                    + "포탈 캡처와 파일 문항 답변은 눌러서 바로 열 수 있는 열람 주소로 담기며, 다운로드 후 7일이 지나면 만료됩니다 "
                    + "(그 전에는 링크만 있으면 로그인 없이 열리므로 파일 관리에 주의). "
                    + "UTF-8(BOM) 인코딩이고 노션 CSV 가져오기·엑셀과 호환됩니다. 파일명은 Content-Disposition의 filename*에 \"14기_지원서_20270310.csv\", "
                    + "filename(한글 미지원 클라이언트용)에 \"applications_14_20270310.csv\" 형식으로 담깁니다. "
                    + "ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping("/export")
    public ResponseEntity<byte[]> exportApplicants(
            @Parameter(description = "제출 상태 (SUBMITTED, LATE_SUBMITTED만 의미 있음)")
            @RequestParam(name = "submitStatus", required = false) List<ApplicantSubmitStatus> submitStatuses,
            @Parameter(description = "지원 파트 id (파트·정원 조회 API의 roundPartId)")
            @RequestParam(name = "roundPartId", required = false) List<Long> roundPartIds,
            @Parameter(description = "결과 (DOCUMENT_FAIL=서류 탈락, DOCUMENT_PASS=서류 합격(최종 결과가 나온 지원자 포함), "
                    + "FINAL_FAIL=최종 탈락, FINAL_PASS=최종 합격, DOCUMENT_NOT_ENTERED=서류 결과 미입력, "
                    + "FINAL_NOT_ENTERED=면접 결과 미입력(서류 합격자 중))")
            @RequestParam(name = "result", required = false) List<ApplicantResultFilter> results,
            @Parameter(description = "이름 또는 학번 검색어 (포함 검색)")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "모집 회차 id (회차 목록 조회 API의 id, 생략하면 현재 회차)") @RequestParam(required = false) Long roundId) {
        ApplicantSearchCondition condition = new ApplicantSearchCondition(
                submitStatuses, roundPartIds, results, keyword);
        CsvFile file = applicantCsvExportService.export(condition, roundId);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(file))
                .body(file.content());
    }

    @Operation(summary = "지원자 상세 조회 (백오피스)",
            description = "회차 지원자의 제출 내용을 반환합니다. applicantId는 전체 지원자 조회 API의 applicantId입니다. "
                    + "roundId를 생략하면 현재 회차이고, 지난 회차 지원자를 볼 때는 목록 조회와 같은 roundId를 넣어주세요. "
                    + "제출 일시, 이름·전화번호·이메일, 1단계 정보(학번·학과·학년·이수 학기·학적·지원 경로·지원 파트·포탈 캡처 URL), "
                    + "고른 면접 가능 시간(날짜별 묶음), 지원 파트의 2단계 문항과 답변 전체(문항 노출 순)를 함께 내려줍니다. "
                    + "객관식 답변은 selectedOptions(고른 보기 id·내용)로, 나머지는 answer로 내려주며, 답하지 않은 선택 문항은 비어 있습니다. "
                    + "해당 회차 지원자가 아니면 404 RECRUITMENT_APPLICANT_NOT_FOUND, "
                    + "아직 지원서를 제출하지 않았으면 404 RECRUITMENT_APPLICATION_NOT_FOUND입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @GetMapping("/{applicantId:\\d+}")
    public ResponseEntity<ApplicantDetailResponse> getApplicantDetail(
            @PathVariable Long applicantId,
            @Parameter(description = "모집 회차 id (회차 목록 조회 API의 id, 생략하면 현재 회차)") @RequestParam(required = false) Long roundId) {
        return ResponseEntity.ok(applicantAdminService.getApplicantDetail(applicantId, roundId));
    }

    @Operation(summary = "지원자 정보 수정 (백오피스)",
            description = "현재 회차 지원자의 이름·전화번호·이메일을 수정합니다 (세 값 모두 보내야 하며 통째로 덮어씁니다). "
                    + "형식은 계정 생성과 같습니다: 이름 10자 이하, 전화번호는 하이픈 없이 01로 시작하는 10~11자리, 이메일 100자 이하. "
                    + "이메일은 로그인 이메일이라 함께 바뀌며 소문자로 저장됩니다. 다음 로그인·비밀번호 재설정부터 새 이메일을 쓰고, "
                    + "이미 로그인한 지원자의 토큰은 그대로 유효합니다. "
                    + "같은 회차의 다른 지원자가 쓰는 이메일이면 409 RECRUITMENT_DUPLICATE_APPLICANT_EMAIL, "
                    + "현재 회차 지원자가 아니면 404 RECRUITMENT_APPLICANT_NOT_FOUND입니다. ADMIN/PRESIDENT 권한이 필요합니다.")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRESIDENT')")
    @PutMapping("/{applicantId:\\d+}")
    public ResponseEntity<ApplicantProfileResponse> updateApplicantProfile(
            @PathVariable Long applicantId, @Valid @RequestBody ApplicantProfileUpdateRequest request) {
        return ResponseEntity.ok(applicantAdminService.updateApplicantProfile(applicantId, request));
    }

    @Operation(summary = "지원자 삭제 (백오피스)",
            description = "현재 회차 지원자를 지원서와 계정까지 모두 삭제합니다 (되돌릴 수 없습니다). "
                    + "결과·2단계 답변·고른 면접 가능 시간·지원서·계정(이름·이메일·전화번호·비밀번호)이 함께 지워지고, "
                    + "포탈 캡처·파일 문항으로 올린 파일도 삭제됩니다. 지원서를 아직 내지 않은 계정도 삭제할 수 있고, "
                    + "결과 공개 예약·공개 상태와 관계없이 삭제됩니다. 다시 지원하려면 이메일 인증부터 새로 가입해야 합니다. "
                    + "현재 회차 지원자가 아니면 404 RECRUITMENT_APPLICANT_NOT_FOUND입니다. "
                    + "되돌릴 수 없는 작업이라 ADMIN 권한만 가능합니다 (PRESIDENT 불가).")
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{applicantId:\\d+}")
    public ResponseEntity<Void> deleteApplicant(@PathVariable Long applicantId) {
        applicantAdminService.deleteApplicant(applicantId);
        return ResponseEntity.noContent().build();
    }

    /**
     * attachment; filename="applications_14_20270310.csv"; filename*=UTF-8''14%EA%B8%B0_...csv
     * 브라우저는 filename*(한글)을 우선 쓰고, filename은 한글을 못 읽는 클라이언트용 영문 이름이다
     * (Spring 기본값은 한글을 _로 바꾼 이름이라 따로 지정).
     */
    private static String contentDisposition(CsvFile file) {
        return ContentDisposition.attachment().filename(file.asciiFileName()).build()
                + "; filename*=UTF-8''" + UriUtils.encode(file.fileName(), StandardCharsets.UTF_8);
    }
}
