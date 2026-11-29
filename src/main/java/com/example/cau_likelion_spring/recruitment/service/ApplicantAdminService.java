package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.global.util.S3Uploader;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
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

    private final ApplicantRepository applicantRepository;
    private final ApplicationRepository applicationRepository;
    private final ResultRepository resultRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final InterviewAnswerRepository interviewAnswerRepository;
    private final PartQuestionLoader partQuestionLoader;
    private final CurrentRoundFinder currentRoundFinder;
    private final S3Uploader s3Uploader;

    /**
     * 현재 회차 지원자의 제출 내용 상세.
     * 다른 회차 지원자이거나 없는 id면 404, 아직 지원서를 내지 않았으면 404 (상세 항목이 모두 제출 내용이므로).
     */
    public ApplicantDetailResponse getApplicantDetail(Long applicantId) {
        Round round = currentRoundFinder.find();
        Applicant applicant = findCurrentRoundApplicant(round, applicantId);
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
                application.getCapInfo(),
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
        Applicant applicant = findCurrentRoundApplicant(round, applicantId);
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
     * FK 순서대로 결과 → 2단계 답변 → 고른 면접 가능 시간 → 지원서 → 계정을 지운다.
     * 지원서를 아직 내지 않은 계정(작성 중·미제출)도 같은 방식으로 지운다.
     * 포탈 캡처·파일 문항 답변의 S3 파일도 지운다 (다른 도메인과 같이 삭제 실패는 로그만 남기고 진행).
     * 지원자 토큰은 id 기준이라 삭제 후에는 이 지원자로 API를 호출해도 지원자를 찾을 수 없다.
     */
    @Transactional
    public void deleteApplicant(Long applicantId) {
        Round round = currentRoundFinder.find();
        Applicant applicant = findCurrentRoundApplicant(round, applicantId);
        List<String> uploadedFileUrls = findUploadedFileUrls(applicant, round);

        resultRepository.deleteAllByApplicant(applicant);
        interviewAnswerRepository.deleteAllByApplicant(applicant);
        applicantInterviewTimeRepository.deleteAllByApplicant(applicant);
        applicationRepository.deleteAllByApplicant(applicant);
        applicantRepository.deleteById(applicant.getId());

        uploadedFileUrls.forEach(s3Uploader::deleteByUrl);
    }

    /**
     * 지원자가 올린 파일 URL (포탈 캡처 + 파일 문항 답변).
     * S3Uploader.deleteByUrl은 URL의 경로를 그대로 키로 써서 지우므로, 우리 버킷 URL만 남긴다
     * (제출 때도 버킷 URL만 받지만, 외부 URL이 섞여 있으면 같은 경로의 다른 파일을 지울 수 있어 한 번 더 거른다).
     */
    private List<String> findUploadedFileUrls(Applicant applicant, Round round) {
        List<String> urls = new ArrayList<>();
        applicationRepository.findByApplicantAndRoundPart_Round(applicant, round).ifPresent(application -> {
            urls.add(application.getCapInfo());
            interviewAnswerRepository.findAllByApplication(application).stream()
                    .filter(answer -> answer.getInterviewQuestion() != null
                            && answer.getInterviewQuestion().getType() == QuestionType.FILE)
                    .map(InterviewAnswer::getAnswer)
                    .forEach(urls::add);
        });
        return urls.stream().filter(s3Uploader::isBucketUrl).toList();
    }

    /** 현재 회차의 지원자 (없는 id이거나 다른 회차 지원자면 404) */
    private Applicant findCurrentRoundApplicant(Round round, Long applicantId) {
        return applicantRepository.findById(applicantId)
                .filter(found -> found.getRound() != null && round.getId().equals(found.getRound().getId()))
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND,
                        "현재 회차의 지원자가 아닙니다. applicantId=" + applicantId));
    }

    /** 지원자가 고른 면접 가능 시간을 날짜별로 묶는다 (지원자 조회 API와 같은 형식) */
    private List<InterviewTimesByDateResponse> findInterviewTimes(Applicant applicant, Round round) {
        Map<LocalDate, List<InterviewTime>> timesByDate = applicantInterviewTimeRepository
                .findAllByApplicantAndInterviewTime_Round(applicant, round).stream()
                .map(ApplicantInterviewTime::getInterviewTime)
                .sorted(Comparator.comparing(InterviewTime::getInterviewDate))
                .collect(Collectors.groupingBy(time -> time.getInterviewDate().toLocalDate(),
                        LinkedHashMap::new, Collectors.toList()));

        return timesByDate.entrySet().stream()
                .map(entry -> InterviewTimesByDateResponse.of(entry.getKey(), entry.getValue(),
                        round.getTimeUnit(), round.getAbleEndTime()))
                .toList();
    }

    /**
     * 지원 파트의 2단계 문항 전체를 노출 순으로, 지원자의 답변과 함께 반환한다 (답하지 않은 선택 문항은 답변 비어 있음).
     * 객관식 답변은 고른 보기 id를 쉼표로 이어 저장하므로(AnswerValidator) 보기 내용으로 풀어서 내려준다.
     */
    private List<ApplicantDetailResponse.AnswerDetail> findAnswers(Application application) {
        Map<Long, String> answerByQuestionId = interviewAnswerRepository.findAllByApplication(application).stream()
                .filter(answer -> answer.getInterviewQuestion() != null)
                .collect(Collectors.toMap(answer -> answer.getInterviewQuestion().getId(),
                        InterviewAnswer::getAnswer, (first, second) -> first));

        return partQuestionLoader.load(application.getRoundPart()).stream()
                .map(partQuestion -> {
                    String answer = answerByQuestionId.get(partQuestion.question().getId());
                    if (partQuestion.isChoice()) {
                        return new ApplicantDetailResponse.AnswerDetail(
                                partQuestion.question().getId(), partQuestion.type(),
                                partQuestion.option().getQuestion(), partQuestion.option().getDetail(),
                                partQuestion.isRequired(), null,
                                toSelectedOptions(answer, partQuestion.choices()));
                    }
                    return new ApplicantDetailResponse.AnswerDetail(
                            partQuestion.question().getId(), partQuestion.type(),
                            partQuestion.script().getQuestion(), partQuestion.script().getDetail(),
                            partQuestion.isRequired(), answer, List.of());
                })
                .toList();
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
