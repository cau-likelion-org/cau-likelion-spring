package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.domain.RecruitmentFileType;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.ApplicationRequest;
import com.example.cau_likelion_spring.recruitment.dto.UploadUrlRequest;
import com.example.cau_likelion_spring.recruitment.dto.UploadUrlResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicationSubmitResponse;
import com.example.cau_likelion_spring.recruitment.dto.FormOptionsResponse;
import com.example.cau_likelion_spring.recruitment.dto.MyApplicationResponse;
import com.example.cau_likelion_spring.recruitment.dto.RoundPartResponse;
import com.example.cau_likelion_spring.recruitment.dto.StudentNumberCheckRequest;
import com.example.cau_likelion_spring.recruitment.dto.StudentNumberCheckResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundPartRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URL;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicationService {

    private final ApplicationRepository applicationRepository;
    private final RoundPartRepository roundPartRepository;
    private final ApplicantRepository applicantRepository;
    private final InterviewTimeRepository interviewTimeRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final InterviewAnswerRepository interviewAnswerRepository;
    private final CurrentRoundFinder currentRoundFinder;
    private final PartQuestionLoader partQuestionLoader;
    private final AnswerValidator answerValidator;
    private final RecruitmentFileStorage recruitmentFileStorage;
    private final TransactionTemplate transactionTemplate;
    private final UploadRateLimiter uploadRateLimiter;

    /**
     * 지원서 1단계 선택지(학년, 학적, 지원 경로, 현재 회차의 지원 파트)를 조회한다.
     * 등록된 파트가 없으면 parts는 빈 목록이다.
     */
    public FormOptionsResponse getFormOptions() {
        Round round = currentRoundFinder.find();
        List<RoundPartResponse> parts = roundPartRepository.findAllByRoundOrderByIdAsc(round).stream()
                .map(RoundPartResponse::from)
                .toList();
        return FormOptionsResponse.of(parts);
    }

    /**
     * 이번 회차에 같은 학번으로 제출된 지원서가 있는지 확인한다 (7.4.1 [다음] 클릭 시).
     * 조회만 하므로 접수 기간은 확인하지 않는다 (기간 판정은 제출 API에서).
     */
    public StudentNumberCheckResponse checkStudentNumber(StudentNumberCheckRequest request) {
        Round round = currentRoundFinder.find();
        boolean exists = applicationRepository.existsByRoundPart_RoundAndStudentNumber(
                round, request.getStudentNumber());
        return StudentNumberCheckResponse.of(exists);
    }

    /**
     * 지원서를 제출한다 (7.4.1~7.4.3). 1단계 정보, 면접 가능 시간, 2단계 답변을 저장한다.
     * 지각 여부는 저장하지 않고 제출 일시와 마감 시각으로 계산한다.
     * 같은 지원자의 중복 제출은 조회로 먼저 막고, 거의 동시에 들어온 두 번째 요청은 DB 유니크(applicant_id)로 막는다.
     * 학번 중복은 DB 유니크 없이 조회로만 막으므로(지원서에 회차 칸이 없음), 거의 동시에 들어온 같은 학번은 둘 다 저장될 수 있다.
     *
     * 처리 순서 (S3를 기다리는 동안 DB 커넥션을 쥐고 있지 않도록, DB를 쓰는 구간만 각각 짧은 트랜잭션으로 감싼다)
     * ① 검증 (기간, 파트, 면접 시간, 중복, 답변)      ─ 읽기 전용 트랜잭션 → 끝나면 커넥션 반납
     * ② 파일 확인 → 임시 폴더에서 정식 폴더로 복사     ─ S3만 (커넥션 없음)
     * ③ 지원서·면접 시간·답변 저장                    ─ 쓰기 트랜잭션 → 끝나면 커넥션 반납
     * 한 요청이 커넥션을 한 번에 하나만, 짧게 쓴다.
     * ②는 성공했는데 ③이 실패하면 정식 폴더에 파일만 남는다 (드문 경우라 그대로 둔다).
     *
     * 주의: 이 메서드에서 ①·③ 밖에서 리포지토리를 직접 부르면 안 된다.
     * NOT_SUPPORTED 범위에서 트랜잭션 없이 DB를 읽으면 Spring이 그 커넥션을 메서드가 끝날 때까지 붙잡아 두고,
     * ③에서 커넥션을 하나 더 빌리려다 동시 제출이 많을 때 커넥션 풀이 교착된다 (부하 테스트에서 확인, #251).
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ApplicationSubmitResponse submit(Long applicantId, ApplicationRequest request) {
        LocalDateTime now = LocalDateTime.now();

        // ① 검증 (읽기 전용 트랜잭션, 끝나면 커넥션 반납)
        SubmitContext context = readOnlyTransaction().execute(status -> validate(applicantId, request, now));
        Applicant applicant = context.applicant();
        Round round = context.round();

        // ② 파일: 전부 확인한 뒤에 복사 (하나라도 잘못되면 아무것도 복사하지 않음). DB 커넥션 없이 S3만 사용
        //    확인하면서 받은 실제 크기는 지원서·답변에 함께 저장한다 (상세 조회 때 S3를 다시 부르지 않도록)
        String tmpDirectory = recruitmentFileStorage.tmpDirectory(round.getId(), applicant.getId());
        String captureKey = request.getCapInfo().trim();
        long captureSize = checkUploadedFile(RecruitmentFileType.CAPTURE, captureKey, tmpDirectory);
        Map<Long, Long> fileSizeByQuestionId = new HashMap<>();
        context.answers().stream()
                .filter(answer -> answer.type() == QuestionType.FILE)
                .forEach(answer -> fileSizeByQuestionId.put(answer.question().getId(),
                        checkUploadedFile(RecruitmentFileType.PORTFOLIO, answer.value(), tmpDirectory)));

        String finalCaptureKey = moveToFinal(captureKey);
        List<AnswerValidator.ValidatedAnswer> answers = context.answers().stream()
                .map(answer -> answer.type() == QuestionType.FILE
                        ? answer.withValue(moveToFinal(answer.value()))
                        : answer)
                .toList();

        // ③ 저장 (쓰기 트랜잭션, 끝나면 커넥션 반납)
        try {
            return transactionTemplate.execute(status -> save(applicant, round, context.roundPart(),
                    context.interviewTimes(), answers, fileSizeByQuestionId, finalCaptureKey, captureSize, request, now));
        } catch (DataIntegrityViolationException e) {
            // 같은 지원자가 거의 동시에 두 번 제출하면 ①의 조회는 둘 다 통과하고, 늦게 저장한 쪽이 applicant_id 유니크에 걸린다.
            // ②에서 복사한 파일은 먼저 저장된 지원서와 같은 경로(같은 임시 파일에서 복사)라 지우면 안 된다.
            if (isDuplicateApplicant(e)) {
                throw new CustomException(ErrorCode.RECRUITMENT_ALREADY_APPLIED);
            }
            throw e;
        }
    }

    /** applicant_id 유니크(Application.UK_APPLICANT) 위반인지. 다른 제약 위반(길이 초과 등)은 그대로 던진다 */
    private static boolean isDuplicateApplicant(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(Application.UK_APPLICANT);
    }

    /** ① 제출 검증. 저장에 필요한 엔티티를 미리 읽어 묶어 둔다 (③에서 다시 조회하지 않도록) */
    private SubmitContext validate(Long applicantId, ApplicationRequest request, LocalDateTime now) {
        Applicant applicant = applicantRepository.findById(applicantId)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND));

        Round round = currentRoundFinder.find();
        validateSubmitTime(round, applicant, now);

        RoundPart roundPart = currentRoundFinder.findRoundPart(round, request.getRoundPartId());
        List<InterviewTime> interviewTimes = findInterviewTimes(round, request.getInterviewTimeIds());
        validateNotDuplicated(round, applicant, request.getStudentNumber());

        List<AnswerValidator.ValidatedAnswer> answers = answerValidator.validate(
                partQuestionLoader.load(roundPart), request.getAnswers());

        return new SubmitContext(applicant, round, roundPart, interviewTimes, answers);
    }

    /** 읽기 전용 트랜잭션 (제출 ① 검증용) */
    private TransactionTemplate readOnlyTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionTemplate.getTransactionManager());
        template.setReadOnly(true);
        return template;
    }

    /** 제출 ①에서 읽어 둔 값 (②·③에서 DB를 다시 읽지 않고 사용) */
    private record SubmitContext(Applicant applicant, Round round, RoundPart roundPart,
                                 List<InterviewTime> interviewTimes,
                                 List<AnswerValidator.ValidatedAnswer> answers) {
    }

    /** 본인 임시 폴더 아래 경로: {랜덤 UUID}/{원본 파일명} (발급 API가 만든 형식) */
    private static final Pattern TMP_FILE_PATH = Pattern.compile("^[0-9a-fA-F-]{36}/[^/]+$");

    /**
     * 지원자가 보낸 임시 파일 키를 확인한다.
     * - 이번 회차·본인의 임시 폴더 파일인지, 발급 API가 만든 형식({랜덤}/{원본 파일명})인지 (남의 파일·엉뚱한 경로 차단)
     * - 확장자가 종류별 규칙에 맞는지
     * - S3에 실제로 올라갔는지, 실제 크기·형식이 규칙 안인지 (출입증으로는 크기를 강제할 수 없어서 여기서 확인)
     * 확인을 통과하면 S3에 올라간 실제 크기(바이트)를 돌려준다.
     */
    private long checkUploadedFile(RecruitmentFileType type, String key, String tmpDirectory) {
        if (!key.startsWith(tmpDirectory) || key.contains("..")
                || !TMP_FILE_PATH.matcher(key.substring(tmpDirectory.length())).matches()) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_FILE,
                    type.getLabel() + " 파일 키가 올바르지 않습니다. 업로드 주소를 다시 발급받아 올려주세요.");
        }
        if (!type.isAllowedExtension(RecruitmentFileType.extensionOf(key))) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_FILE,
                    type.getLabel() + "는 " + String.join(", ", type.getExtensions()) + " 파일만 올릴 수 있습니다.");
        }

        RecruitmentFileStorage.FileInfo info = recruitmentFileStorage.getFileInfo(key)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_FILE_NOT_UPLOADED,
                        type.getLabel() + " 파일이 업로드되지 않았습니다. 다시 올려주세요."));
        if (!type.isAllowedSize(info.size()) || !type.isAllowedContentType(info.contentType())) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_FILE,
                    type.getLabel() + " 파일의 형식이나 크기가 올바르지 않습니다.");
        }
        return info.size();
    }

    /** 임시 폴더 → 정식 폴더로 복사하고 정식 키를 돌려준다 (임시 파일은 수명 주기 규칙으로 자동 삭제) */
    private String moveToFinal(String tmpKey) {
        String finalKey = recruitmentFileStorage.toFinalKey(tmpKey);
        recruitmentFileStorage.copy(tmpKey, finalKey);
        return finalKey;
    }

    private ApplicationSubmitResponse save(Applicant applicant, Round round, RoundPart roundPart,
                                           List<InterviewTime> interviewTimes,
                                           List<AnswerValidator.ValidatedAnswer> answers,
                                           Map<Long, Long> fileSizeByQuestionId,
                                           String captureKey, long captureSize,
                                           ApplicationRequest request, LocalDateTime now) {
        Application application = applicationRepository.save(Application.builder()
                .applicant(applicant)
                .roundPart(roundPart)
                .studentNumber(request.getStudentNumber())
                .department(request.getDepartment())
                .grade(request.getGrade())
                .semester(request.getSemester())
                .enrollment(request.getEnrollment())
                .capInfo(captureKey)
                .capInfoSize(captureSize)
                .source(request.getSource())
                .submitAt(now)
                .build());

        applicantInterviewTimeRepository.saveAll(interviewTimes.stream()
                .map(interviewTime -> ApplicantInterviewTime.builder()
                        .applicant(applicant)
                        .interviewTime(interviewTime)
                        .build())
                .toList());

        interviewAnswerRepository.saveAll(answers.stream()
                .map(answer -> InterviewAnswer.builder()
                        .interviewQuestion(answer.question())
                        .roundPart(roundPart)
                        .round(round)
                        .application(application)
                        .applicant(applicant)
                        .answer(answer.value())
                        .fileSize(answer.type() == QuestionType.FILE
                                ? fileSizeByQuestionId.get(answer.question().getId())
                                : null)
                        .build())
                .toList());

        return ApplicationSubmitResponse.from(application);
    }

    /**
     * 지원자 파일 업로드 출입증(presigned URL)을 발급한다.
     * 서버는 파일을 받지 않고, 브라우저가 이 주소로 S3 임시 폴더에 직접 올린다.
     *
     * - 지금 제출할 수 있는 지원자만 발급 (제출 API와 같은 기간 기준: 접수 중이거나, 마감 후라도 폼 진입이 마감 전)
     * - 이미 제출한 지원자는 발급하지 않음 (제출 후 수정 불가)
     * - 확장자·형식·크기를 종류별 규칙으로 검사. 크기는 출입증으로 강제할 수 없어 제출 때 S3에서 다시 확인한다
     * - 지원자별 발급 횟수 제한 (한 번에 20회, 30초마다 1회 회복, UploadRateLimiter). DB 조회 전에 먼저 확인한다
     */
    public UploadUrlResponse createUploadUrl(Long applicantId, UploadUrlRequest request) {
        uploadRateLimiter.consume(applicantId);
        LocalDateTime now = LocalDateTime.now();

        Applicant applicant = applicantRepository.findById(applicantId)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND));
        Round round = currentRoundFinder.find();
        validateSubmitTime(round, applicant, now);
        if (applicationRepository.existsByApplicantAndRoundPart_Round(applicant, round)) {
            throw new CustomException(ErrorCode.RECRUITMENT_ALREADY_APPLIED);
        }

        RecruitmentFileType type = request.getType();
        // 원본 파일명은 정리해서 키 끝에 넣는다 (상세 화면 표시·다운로드 이름용). 확장자 검사도 정리한 이름으로
        String safeFileName = RecruitmentFileStorage.sanitizeFileName(request.getFileName());
        String extension = RecruitmentFileType.extensionOf(safeFileName);
        if (!type.isAllowedExtension(extension)) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_FILE,
                    type.getLabel() + "는 " + String.join(", ", type.getExtensions()) + " 파일만 올릴 수 있습니다.");
        }
        if (!type.isAllowedContentType(request.getContentType())) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_FILE,
                    "지원하지 않는 파일 형식입니다. contentType=" + request.getContentType());
        }
        if (!type.isAllowedSize(request.getSize())) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_FILE,
                    type.getLabel() + "는 " + (type.getMaxSize() / (1024 * 1024)) + "MB 이하만 올릴 수 있습니다.");
        }

        // 서명에 묶이는 형식은 부가 정보(charset 등)를 뗀 소문자 값으로 통일한다
        String contentType = request.getContentType().split(";")[0].trim().toLowerCase(Locale.ROOT);
        String key = recruitmentFileStorage.newTmpKey(round.getId(), applicant.getId(), safeFileName);
        URL uploadUrl = recruitmentFileStorage.createUploadUrl(key, contentType);

        return new UploadUrlResponse(key, uploadUrl.toString(), contentType,
                now.plus(RecruitmentFileStorage.UPLOAD_URL_TTL));
    }

    /**
     * 로그인한 지원자의 이번 회차 제출 내역을 조회한다 (7.3.3).
     * 미제출이면 접수 중인지만 알려준다 (지각 제출 가능 여부는 반영하지 않는다).
     */
    public MyApplicationResponse getMyApplication(Long applicantId) {
        Applicant applicant = applicantRepository.findById(applicantId)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND));
        Round round = currentRoundFinder.find();

        LocalDateTime now = LocalDateTime.now();
        boolean applyOpen = round.isInApplyPeriod(now);

        return applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)
                .map(application -> MyApplicationResponse.submitted(application, applyOpen))
                .orElseGet(() -> MyApplicationResponse.notSubmitted(applyOpen));
    }

    /**
     * 접수 시작 전이면 차단, 마감 전이면 정상 제출,
     * 마감 후 1시간까지는 폼 진입 시각이 마감 전인 지원자만 지각 제출로 허용하고,
     * 그 뒤로는 아무도 제출할 수 없다 (7.4.3).
     */
    private void validateSubmitTime(Round round, Applicant applicant, LocalDateTime now) {
        if (round.isInApplyPeriod(now)) {
            return;
        }
        LocalDateTime applyEndAt = round.getApplyPeriod().getEndAt();
        if (!round.isApplyStarted(now) || applyEndAt == null) {
            throw new CustomException(ErrorCode.RECRUITMENT_NOT_IN_APPLY_PERIOD);
        }
        // 여기부터는 마감 후
        if (!round.getApplyPeriod().isInLateSubmitWindow(now)) {
            throw new CustomException(ErrorCode.RECRUITMENT_NOT_IN_APPLY_PERIOD, "서류 접수 기간이 종료되었습니다.");
        }
        LocalDateTime formEnteredAt = applicant.getFormEnteredAt();
        if (formEnteredAt == null || formEnteredAt.isAfter(applyEndAt)) {
            throw new CustomException(ErrorCode.RECRUITMENT_NOT_IN_APPLY_PERIOD, "서류 접수 기간이 종료되었습니다.");
        }
    }

    /** 면접 시간이 전부 있고, 이번 회차 것이고, 중복이 없는지 확인한다 */
    private List<InterviewTime> findInterviewTimes(Round round, List<Long> interviewTimeIds) {
        Set<Long> distinctIds = new HashSet<>(interviewTimeIds);
        if (distinctIds.size() != interviewTimeIds.size()) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_INTERVIEW_TIME, "면접 가능 시간이 중복되었습니다.");
        }

        List<InterviewTime> interviewTimes = interviewTimeRepository.findAllById(distinctIds);
        boolean allInRound = interviewTimes.stream()
                .allMatch(interviewTime -> interviewTime.getRound() != null
                        && round.getId().equals(interviewTime.getRound().getId()));
        if (interviewTimes.size() != distinctIds.size() || !allInRound) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_INTERVIEW_TIME);
        }
        return interviewTimes;
    }

    /** 이 지원자가 이번 회차에 이미 냈는지, 같은 학번이 이번 회차에 있는지 확인한다 */
    private void validateNotDuplicated(Round round, Applicant applicant, String studentNumber) {
        if (applicationRepository.existsByApplicantAndRoundPart_Round(applicant, round)) {
            throw new CustomException(ErrorCode.RECRUITMENT_ALREADY_APPLIED);
        }
        if (applicationRepository.existsByRoundPart_RoundAndStudentNumber(round, studentNumber)) {
            throw new CustomException(ErrorCode.RECRUITMENT_DUPLICATE_STUDENT_NUMBER);
        }
    }
}
