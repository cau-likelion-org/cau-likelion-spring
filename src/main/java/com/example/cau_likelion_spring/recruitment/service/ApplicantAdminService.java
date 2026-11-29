package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSearchCondition;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 백오피스 지원자 관리 (운영자용).
 * 현재 회차에 가입한 지원자 전체를 지원서·결과와 함께 보여준다 (지원서를 아직 안 낸 계정도 포함).
 *
 * 지원자 → 지원서 → 결과를 각각 한 번씩만 조회하고 메모리에서 합친다 (지원자 수만큼 쿼리가 늘지 않게).
 * 필터·검색도 합친 뒤 메모리에서 한다 (제출 상태는 저장값이 아니라 마감 시각·현재 시각으로 계산하는 값이고,
 * 한 회차 지원자가 수백 명 수준이라 DB에서 거르는 이점이 크지 않다).
 * 지원서는 회차당 지원자 1개(ApplicationService에서 중복 제출 차단), 결과는 지원서당 1개다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicantAdminService {

    private final ApplicantRepository applicantRepository;
    private final ApplicationRepository applicationRepository;
    private final ResultRepository resultRepository;
    private final CurrentRoundFinder currentRoundFinder;

    /** 현재 회차의 지원자 중 조건에 맞는 지원자 (가입 순) */
    public List<ApplicantSummaryResponse> getApplicants(ApplicantSearchCondition condition) {
        Round round = currentRoundFinder.find();
        LocalDateTime now = LocalDateTime.now();

        List<Applicant> applicants = applicantRepository.findAllByRoundOrderByIdAsc(round);
        List<Application> applications = applicationRepository.findAllByRoundPart_Round(round);

        Map<Long, Application> applicationByApplicantId = applications.stream()
                .collect(Collectors.toMap(application -> application.getApplicant().getId(),
                        Function.identity(), (first, second) -> first));
        Map<Long, Result> resultByApplicationId = applications.isEmpty() ? Map.of()
                : resultRepository.findAllByApplicationIn(applications).stream()
                        .collect(Collectors.toMap(result -> result.getApplication().getId(),
                                Function.identity(), (first, second) -> first));

        return applicants.stream()
                .map(applicant -> {
                    Application application = applicationByApplicantId.get(applicant.getId());
                    Result result = application == null ? null : resultByApplicationId.get(application.getId());
                    return ApplicantSummaryResponse.of(applicant, application, result, round.getDeadLine(), now);
                })
                .filter(condition::matches)
                .toList();
    }
}
