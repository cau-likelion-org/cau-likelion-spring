package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTimeSetting;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.DocumentResultRequest;
import com.example.cau_likelion_spring.recruitment.dto.DocumentResultResponse;
import com.example.cau_likelion_spring.recruitment.dto.FinalResultRequest;
import com.example.cau_likelion_spring.recruitment.dto.FinalResultResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewInfoResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleRequest;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleResponse.Warning;
import com.example.cau_likelion_spring.recruitment.dto.InterviewScheduleResponse.WarningType;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse.TimeSlot;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 백오피스 서류 결과·확정 면접 일정·면접(최종) 결과 입력 (현재 회차 제출자 한정).
 *
 * 결과(Result)는 지원서 제출 시 만들지 않으므로, 처음 입력할 때 만들고 이후에는 덮어쓴다 (이력 미보관).
 * 서류 결과 공개 예약 중(RESERVED)에는 서류 결과·면접 일정 입력이 잠긴다 (예약 취소 후 수정).
 * 면접(최종) 결과는 서류 합격자만 입력할 수 있다.
 * 최종 결과 공개 예약 중(RESERVED)에는 면접 결과 입력이 잠긴다.
 * TODO: 공개 후 변경 규칙(합격 변경 시 면접 정보 필수 등)은 공개 후 수정 기능(7.8.1·7.8.2)과 함께 추가
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ResultAdminService {

    private final CurrentRoundFinder currentRoundFinder;
    private final ApplicationRepository applicationRepository;
    private final ResultRepository resultRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final ApplicantRepository applicantRepository;

    /**
     * 요청한 지원서들의 서류 결과를 한 번에 저장한다. 하나라도 잘못된 id가 있으면 아무것도 저장하지 않는다.
     * 불합격으로 바꾸면 면접 결과·확정 면접 일정도 함께 비워지므로(Result.changeDocumentResult),
     * 면접 결과가 잠기는 최종 결과 공개 예약 중에도 수정할 수 없다.
     */
    @Transactional
    public List<DocumentResultResponse> updateDocumentResults(DocumentResultRequest request) {
        List<Long> applicationIds = request.applicationIds();
        Round round = currentRoundFinder.find();
        validateDocumentNotReserved(round);
        validateFinalNotReserved(round);
        List<Application> applications = findCurrentRoundApplications(round, applicationIds);

        Map<Long, Result> resultByApplicationId = resultRepository.findAllByApplicationIn(applications).stream()
                .collect(Collectors.toMap(result -> result.getApplication().getId(),
                        Function.identity(), (first, second) -> first, HashMap::new)); // 새로 만든 결과도 넣으므로 변경 가능한 맵

        List<Result> newResults = new ArrayList<>();
        for (Application application : applications) {
            Result result = resultByApplicationId.get(application.getId());
            if (result == null) {
                Result created = Result.builder()
                        .application(application)
                        .applicant(application.getApplicant())
                        .documentResult(request.result())
                        .build();
                newResults.add(created);
                resultByApplicationId.put(application.getId(), created);
            } else {
                result.changeDocumentResult(request.result()); // 영속 상태라 더티 체킹으로 반영
            }
        }
        resultRepository.saveAll(newResults);

        // 요청한 순서대로 응답
        return applicationIds.stream()
                .map(resultByApplicationId::get)
                .map(DocumentResultResponse::from)
                .toList();
    }

    /**
     * 요청한 지원서들의 면접(최종) 결과를 한 번에 저장한다 (덮어쓰기).
     * 서류 합격자만 입력할 수 있고, 하나라도 잘못된 id가 있으면 아무것도 저장하지 않는다.
     */
    @Transactional
    public List<FinalResultResponse> updateFinalResults(FinalResultRequest request) {
        List<Long> applicationIds = request.applicationIds();
        Round round = currentRoundFinder.find();
        validateFinalNotReserved(round);
        List<Application> applications = findCurrentRoundApplications(round, applicationIds);

        // 서류 합격자는 서류 결과 입력 시 Result가 만들어져 있으므로, 없거나 합격이 아니면 입력 불가
        Map<Long, Result> resultByApplicationId = resultRepository.findAllByApplicationIn(applications).stream()
                .collect(Collectors.toMap(result -> result.getApplication().getId(),
                        Function.identity(), (first, second) -> first));
        List<Long> notPassedIds = applicationIds.stream()
                .filter(id -> {
                    Result result = resultByApplicationId.get(id);
                    return result == null || !result.isDocumentPassed();
                })
                .toList();
        if (!notPassedIds.isEmpty()) {
            throw new CustomException(ErrorCode.RECRUITMENT_NOT_DOCUMENT_PASSED,
                    "서류 합격자만 면접 결과를 입력할 수 있습니다. applicationIds=" + notPassedIds);
        }

        // 요청한 순서대로 저장·응답 (영속 상태라 더티 체킹으로 반영)
        List<FinalResultResponse> responses = new ArrayList<>();
        for (Long applicationId : applicationIds) {
            Result result = resultByApplicationId.get(applicationId);
            result.changeFinalResult(request.result());
            responses.add(FinalResultResponse.from(result));
        }
        return responses;
    }

    /**
     * 지원자 한 명의 확정 면접 일시·장소를 저장한다 (덮어쓰기).
     * 서류 합격자만 입력할 수 있다. 장소는 비워 보내면 지워진다.
     * 지원자 가능 시간 밖이거나 같은 일시 중복 배정이어도 저장하고, 응답의 warnings로 알린다.
     */
    @Transactional
    public InterviewScheduleResponse updateInterviewSchedule(Long applicationId, InterviewScheduleRequest request) {
        Round round = currentRoundFinder.find();
        validateDocumentNotReserved(round);
        Application application = applicationRepository.findByIdAndRoundPart_Round(applicationId, round)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICATION_NOT_FOUND,
                        "현재 회차에 제출된 지원서가 아닙니다. applicationId=" + applicationId));

        Result result = resultRepository.findByApplication(application)
                .filter(Result::isDocumentPassed)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_NOT_DOCUMENT_PASSED,
                        "서류 합격자만 면접 일정을 입력할 수 있습니다. applicationId=" + applicationId));

        String spot = StringUtils.hasText(request.fixedInterviewSpot()) ? request.fixedInterviewSpot().trim() : null;
        result.changeInterviewSchedule(request.fixedInterviewDate(), spot); // 영속 상태라 더티 체킹으로 반영

        return InterviewScheduleResponse.of(result, checkScheduleWarnings(round, application, request.fixedInterviewDate()));
    }

    /**
     * 면접 정보 입력 화면용: 서류 합격자 전원의 고른 면접 가능 시간과 확정 면접 일정 (roundId가 없으면 현재 회차).
     * 순서는 지원자 목록과 같이 제출 일시 최신순이다. 테이블별로 한 번씩만 조회해 메모리에서 합친다.
     */
    @Transactional(readOnly = true)
    public List<InterviewInfoResponse> getInterviewInfos(Long roundId) {
        Round round = currentRoundFinder.findOrCurrent(roundId);
        List<Application> applications = applicationRepository.findAllByRoundPart_Round(round);
        if (applications.isEmpty()) {
            return List.of();
        }

        Map<Long, List<InterviewTime>> pickedByApplicantId = applicantInterviewTimeRepository
                .findAllByInterviewTime_Round(round).stream()
                .collect(Collectors.groupingBy(picked -> picked.getApplicant().getId(),
                        Collectors.mapping(ApplicantInterviewTime::getInterviewTime, Collectors.toList())));
        InterviewTimeSetting setting = round.getInterviewTimeSetting();
        // 이름은 회차 지원자를 한 번에 조회해서 붙인다 (결과마다 지원자를 따로 조회하지 않게)
        Map<Long, String> nameByApplicantId = applicantRepository.findAllByRoundOrderByIdAsc(round).stream()
                .collect(Collectors.toMap(Applicant::getId, Applicant::getName));

        return resultRepository.findAllByApplicationIn(applications).stream()
                .filter(Result::isDocumentPassed)
                .sorted(Comparator.comparing((Result result) -> result.getApplication().getSubmitAt(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(result -> result.getApplicant().getId(), Comparator.reverseOrder()))
                .map(result -> InterviewInfoResponse.of(result, nameByApplicantId.get(result.getApplicant().getId()),
                        InterviewTimesByDateResponse.groupByDate(
                        pickedByApplicantId.getOrDefault(result.getApplicant().getId(), List.of()),
                        setting.getSlotHours(), setting.getDailyEndTime())))
                .toList();
    }

    /**
     * 요청한 id가 모두 현재 회차에 제출된 지원서인지 확인하고 반환한다.
     * id가 중복되면 400, 하나라도 현재 회차 지원서가 아니면 404 (이때는 아무것도 저장하지 않는다).
     */
    private List<Application> findCurrentRoundApplications(Round round, List<Long> applicationIds) {
        Set<Long> distinctIds = new HashSet<>(applicationIds);
        if (distinctIds.size() != applicationIds.size()) {
            throw new CustomException(ErrorCode.RECRUITMENT_DUPLICATE_APPLICATION_ID,
                    "같은 지원서가 중복으로 요청되었습니다. applicationIds=" + applicationIds);
        }

        List<Application> applications = applicationRepository.findAllByIdInAndRoundPart_Round(distinctIds, round);
        if (applications.size() != distinctIds.size()) {
            Set<Long> foundIds = applications.stream().map(Application::getId).collect(Collectors.toSet());
            List<Long> missingIds = applicationIds.stream().filter(id -> !foundIds.contains(id)).toList();
            throw new CustomException(ErrorCode.RECRUITMENT_APPLICATION_NOT_FOUND,
                    "현재 회차에 제출된 지원서가 아닙니다. applicationIds=" + missingIds);
        }
        return applications;
    }

    /** 최종 결과 공개 예약 중에는 면접 결과를 입력할 수 없다 */
    private void validateFinalNotReserved(Round round) {
        if (round.isFinalResultLocked(LocalDateTime.now())) {
            throw new CustomException(ErrorCode.RECRUITMENT_RESULT_LOCKED,
                    "최종 결과 공개 예약 중에는 수정할 수 없습니다. 예약을 취소한 후 수정해주세요.");
        }
    }

    /** 서류 결과 공개 예약 중에는 서류 결과·면접 일정을 입력할 수 없다 */
    private void validateDocumentNotReserved(Round round) {
        if (round.isDocumentResultLocked(LocalDateTime.now())) {
            throw new CustomException(ErrorCode.RECRUITMENT_RESULT_LOCKED,
                    "서류 결과 공개 예약 중에는 수정할 수 없습니다. 예약을 취소한 후 수정해주세요.");
        }
    }

    /**
     * 확정 일시가 지원자가 고른 칸 안인지 ([시작, 끝)).
     * 칸 끝은 화면에 보여주는 것과 같은 규칙으로 계산한다 (시작 + slotHours, 하루 종료 시각을 넘으면 종료 시각. TimeSlot 참고).
     * slotHours가 비어 있는 예전 데이터는 끝을 알 수 없어 시작 시각과 같을 때만 칸 안으로 본다.
     */
    private boolean isWithinSlot(LocalDateTime fixedInterviewDate, LocalDateTime slotStart, InterviewTimeSetting setting) {
        LocalTime slotEndTime = TimeSlot.of(null, slotStart.toLocalTime(),
                setting.getSlotHours(), setting.getDailyEndTime()).getEndTime();
        if (slotEndTime == null) {
            return fixedInterviewDate.equals(slotStart);
        }
        LocalDateTime slotEnd = slotStart.toLocalDate().atTime(slotEndTime);
        return !fixedInterviewDate.isBefore(slotStart) && fixedInterviewDate.isBefore(slotEnd);
    }

    /**
     * 확정 면접 일정 경고 (저장은 막지 않는다).
     * - 지원자가 고른 면접 가능 시간 칸([시작, 끝)) 중 어디에도 속하지 않는 일시
     * - 현재 회차에서 같은 일시에 다른 지원자가 이미 배정됨
     */
    private List<Warning> checkScheduleWarnings(Round round, Application application, LocalDateTime fixedInterviewDate) {
        List<Warning> warnings = new ArrayList<>();

        InterviewTimeSetting setting = round.getInterviewTimeSetting();
        boolean inAvailableTime = applicantInterviewTimeRepository
                .findAllByApplicantAndInterviewTime_Round(application.getApplicant(), round).stream()
                .map(selected -> selected.getInterviewTime().getInterviewDate())
                .anyMatch(slotStart -> isWithinSlot(fixedInterviewDate, slotStart, setting));
        if (!inAvailableTime) {
            warnings.add(new Warning(WarningType.OUT_OF_AVAILABLE_TIME, "지원자가 선택한 면접 가능 시간이 아닙니다."));
        }

        long sameTimeCount = resultRepository.countOthersAtSameInterviewDate(round, application, fixedInterviewDate);
        if (sameTimeCount > 0) {
            warnings.add(new Warning(WarningType.DUPLICATE_SCHEDULE,
                    "같은 일시에 이미 배정된 지원자가 " + sameTimeCount + "명 있습니다."));
        }
        return warnings;
    }
}
