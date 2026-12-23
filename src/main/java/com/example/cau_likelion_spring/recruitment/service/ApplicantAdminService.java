package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTimeSetting;
import com.example.cau_likelion_spring.recruitment.domain.Options;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantDetailResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantProfileResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantProfileUpdateRequest;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSearchCondition;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
 *
 * 상세 조회는 제출한 지원서의 1단계 정보, 고른 면접 가능 시간, 지원 파트의 2단계 문항과 답변을 함께 보여준다.
 * 정보 수정은 이름·전화번호·이메일만 가능하고, 이메일은 로그인 이메일이라 회차 안에서 겹치면 안 된다.
 * 삭제는 지원서와 계정을 모두 지운다 (결과 공개 상태와 관계없이 언제든 가능).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicantAdminService {

    private static final Comparator<ApplicantSummaryResponse> LIST_ORDER = Comparator
            .comparing(ApplicantSummaryResponse::submittedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(ApplicantSummaryResponse::applicantId, Comparator.reverseOrder());

    private final ApplicantRepository applicantRepository;
    private final ApplicationRepository applicationRepository;
    private final ResultRepository resultRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final InterviewAnswerRepository interviewAnswerRepository;
    private final PartQuestionLoader partQuestionLoader;
    private final CurrentRoundFinder currentRoundFinder;
    private final ApplicantDataEraser applicantDataEraser;
    private final StatsSnapshotService statsSnapshotService;
    private final RecruitmentFileStorage recruitmentFileStorage;

    /**
     * 회차 지원자의 제출 내용 상세 (roundId가 없으면 현재 회차, 지난 회차 조회 가능).
     * 다른 회차 지원자이거나 없는 id면 404, 아직 지원서를 내지 않았으면 404 (상세 항목이 모두 제출 내용이므로).
     */
    public ApplicantDetailResponse getApplicantDetail(Long applicantId, Long roundId) {
        Round round = currentRoundFinder.findOrCurrent(roundId);
        Applicant applicant = findRoundApplicant(round, applicantId);
        Application application = applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICATION_NOT_FOUND,
                        "아직 지원서를 제출하지 않은 지원자입니다. applicantId=" + applicantId));

        return new ApplicantDetailResponse(
                applicant.getId(),
                application.getId(),
                application.getSubmitAt(),
                applicant.getName(),
                applicant.getPhone(),
                applicant.getEmail(),
                application.getStudentNumber(),
                application.getDepartment(),
                application.getGrade(),
                application.getSemester(),
                application.getEnrollment(),
                application.getSource(),
                application.getRoundPart().getId(),
                application.getRoundPart().getPart(),
                toViewUrl(application.getCapInfo()),
                recruitmentFileStorage.fileNameOf(application.getCapInfo()),
                application.getCapInfoSize(),
                findInterviewTimes(applicant, round),
                findAnswers(application));
    }

    /**
     * 현재 회차 지원자의 이름·전화번호·이메일을 수정한다 (세 값 모두 덮어쓰기).
     * 이메일은 가입 때처럼 소문자로 저장하고, 같은 회차의 다른 지원자가 쓰는 이메일이면 409.
     * 로그인·비밀번호 재설정은 이메일로 계정을 찾으므로 다음부터 새 이메일로 로그인한다
     * (지원자 토큰은 id 기준이라 이미 로그인한 세션은 그대로 유지된다).
     */
    @Transactional
    public ApplicantProfileResponse updateApplicantProfile(Long applicantId, ApplicantProfileUpdateRequest request) {
        Round round = currentRoundFinder.find();
        Applicant applicant = findRoundApplicant(round, applicantId);
        String email = request.email().strip().toLowerCase(Locale.ROOT);

        if (!email.equals(applicant.getEmail())) {
            applicantRepository.findByRoundAndEmail(round, email).ifPresent(other -> {
                throw new CustomException(ErrorCode.RECRUITMENT_DUPLICATE_APPLICANT_EMAIL,
                        "이번 회차에 같은 이메일로 가입한 지원자가 있습니다. email=" + email);
            });
        }

        applicant.updateProfile(request.name().strip(), request.phone(), email);
        try {
            applicantRepository.saveAndFlush(applicant);
        } catch (DataIntegrityViolationException e) {
            // 같은 이메일로 거의 동시에 가입·수정이 들어와 (round_id, email) 유니크에 걸린 경우
            throw new CustomException(ErrorCode.RECRUITMENT_DUPLICATE_APPLICANT_EMAIL);
        }
        return ApplicantProfileResponse.from(applicant);
    }

    /**
     * 현재 회차 지원자를 지원서·계정까지 모두 삭제한다 (되돌릴 수 없음, 결과 공개 상태와 관계없이 가능).
     * 실제 삭제는 ApplicantDataEraser가 한다 (보관 기간 파기와 같은 방식, 업로드 파일은 커밋 후 삭제).
     * 지원서를 아직 내지 않은 계정(작성 중·미제출)도 같은 방식으로 지운다.
     *
     * 회차가 이미 끝났으면(결과 확인 종료 후) 지우기 전에 통계 스냅샷을 먼저 만든다
     * (스냅샷이 없을 때 원본을 지우면 그만큼 빠진 통계가 영구히 저장되므로).
     * 진행 중인 회차에서는 만들지 않는다 (스냅샷은 회차당 한 번만 만들어져서, 진행 중에 만들면 이후 지원이 빠진 채 고정됨).
     */
    @Transactional
    public void deleteApplicant(Long applicantId) {
        Round round = currentRoundFinder.find();
        Applicant applicant = findRoundApplicant(round, applicantId);
        if (round.isResultCheckClosed(LocalDateTime.now())) {
            statsSnapshotService.createSnapshotIfAbsent(round);
        }
        applicantDataEraser.erase(List.of(applicant));
    }

    /** 해당 회차의 지원자 (없는 id이거나 다른 회차 지원자면 404) */
    private Applicant findRoundApplicant(Round round, Long applicantId) {
        return applicantRepository.findById(applicantId)
                .filter(found -> found.getRound() != null && round.getId().equals(found.getRound().getId()))
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND,
                        "해당 회차의 지원자가 아닙니다. roundId=" + round.getId() + ", applicantId=" + applicantId));
    }

    /** 지원자가 고른 면접 가능 시간을 날짜별로 묶는다 (지원자 조회 API와 같은 형식) */
    private List<InterviewTimesByDateResponse> findInterviewTimes(Applicant applicant, Round round) {
        List<InterviewTime> picked = applicantInterviewTimeRepository
                .findAllByApplicantAndInterviewTime_Round(applicant, round).stream()
                .map(ApplicantInterviewTime::getInterviewTime)
                .toList();
        InterviewTimeSetting setting = round.getInterviewTimeSetting();
        return InterviewTimesByDateResponse.groupByDate(picked, setting.getSlotHours(), setting.getDailyEndTime());
    }

    /**
     * 지원 파트의 2단계 문항 전체를 노출 순으로, 지원자의 답변과 함께 반환한다 (답하지 않은 선택 문항은 답변 비어 있음).
     * 객관식 답변은 고른 보기 id를 쉼표로 이어 저장하므로(AnswerValidator) 보기 내용으로 풀어서 내려준다.
     */
    private List<ApplicantDetailResponse.AnswerDetail> findAnswers(Application application) {
        Map<Long, InterviewAnswer> answerByQuestionId = interviewAnswerRepository.findAllByApplication(application).stream()
                .filter(answer -> answer.getInterviewQuestion() != null)
                .collect(Collectors.toMap(answer -> answer.getInterviewQuestion().getId(),
                        Function.identity(), (first, second) -> first));

        return partQuestionLoader.load(application.getRoundPart()).stream()
                .map(partQuestion -> {
                    InterviewAnswer saved = answerByQuestionId.get(partQuestion.question().getId());
                    String answer = saved == null ? null : saved.getAnswer();
                    if (partQuestion.isChoice()) {
                        return new ApplicantDetailResponse.AnswerDetail(
                                partQuestion.question().getId(), partQuestion.type(),
                                partQuestion.option().getQuestion(), partQuestion.option().getDetail(),
                                partQuestion.isRequired(), null, null, null,
                                toSelectedOptions(answer, partQuestion.choices()));
                    }
                    boolean file = partQuestion.type() == QuestionType.FILE;
                    return new ApplicantDetailResponse.AnswerDetail(
                            partQuestion.question().getId(), partQuestion.type(),
                            partQuestion.script().getQuestion(), partQuestion.script().getDetail(),
                            partQuestion.isRequired(),
                            file ? toViewUrl(answer) : answer,
                            file ? recruitmentFileStorage.fileNameOf(answer) : null,
                            file && saved != null ? saved.getFileSize() : null,
                            List.of());
                })
                .toList();
    }

    /**
     * 리크루팅 파일 키를 10분짜리 열람 주소로 바꾼다 (포탈 캡처, 파일 문항 답변).
     * recruitment/ 경로는 비공개라 DB의 키를 그대로 주면 프론트가 열 수 없다.
     * 리크루팅 파일 키가 아닌 값(예전 데이터의 공개 URL, 빈 값)은 그대로 둔다.
     */
    private String toViewUrl(String value) {
        if (!recruitmentFileStorage.isRecruitmentKey(value)) {
            return value;
        }
        return recruitmentFileStorage.createViewUrl(value).toString();
    }

    /** "21,23" → 고른 순서대로 보기 id·내용 (지금 문항에 없는 id는 건너뛴다) */
    private List<ApplicantDetailResponse.SelectedOption> toSelectedOptions(String answer, List<Options> choices) {
        if (answer == null || answer.isBlank()) {
            return List.of();
        }
        Map<Long, Options> choiceById = choices.stream()
                .collect(Collectors.toMap(Options::getId, Function.identity(), (first, second) -> first));
        return Arrays.stream(answer.split(","))
                .map(String::strip)
                .filter(id -> id.matches("\\d+"))
                .map(Long::valueOf)
                .map(choiceById::get)
                .filter(Objects::nonNull)
                .map(choice -> new ApplicantDetailResponse.SelectedOption(choice.getId(), choice.getField()))
                .toList();
    }

    /**
     * 회차의 지원자 중 조건에 맞는 지원자 (roundId가 없으면 현재 회차).
     * 제출한 지원자(지각 제출 포함)를 제출 일시 최신순으로 먼저, 제출하지 않은 계정(작성 중·미제출)을 그 아래 가입 최신순으로 둔다.
     */
    public List<ApplicantSummaryResponse> getApplicants(ApplicantSearchCondition condition, Long roundId) {
        Round round = currentRoundFinder.findOrCurrent(roundId);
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
                    return ApplicantSummaryResponse.of(applicant, application, result, round.getApplyPeriod().getEndAt(), now);
                })
                .filter(condition::matches)
                .sorted(LIST_ORDER)
                .toList();
    }
}
