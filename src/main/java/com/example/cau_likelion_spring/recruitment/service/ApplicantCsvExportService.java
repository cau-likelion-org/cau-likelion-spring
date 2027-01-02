package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Options;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSearchCondition;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse.TimeSlot;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundPartRepository;
import com.example.cau_likelion_spring.recruitment.service.PartQuestionLoader.PartQuestion;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 백오피스 지원서 CSV 다운로드 (평가용 노션 이관, 파트별 파일·결과별 메일 명단용).
 *
 * 대상: 지원자 목록 API와 같은 필터·검색을 적용한 뒤, 지원서를 낸 지원자(정상 제출·지각 제출)만 담는다.
 * 구조: 파일 1개 / 지원자 1명 = 1행 / 첫 행은 열 이름. 행 순서는 지원자 목록과 같다(가입 순).
 * 열: 기본 정보 → 1단계 → 면접(가능 시간·확정 일정) → 결과 → 2단계 문항.
 * 2단계 문항 열: 파트 필터가 있으면 그 파트들, 없으면 회차 전체 파트의 문항을 파트 순 → 문항 노출 순으로 둔다.
 *   파트마다 문항이 달라 다른 파트 문항 칸은 비어 있고, 파트끼리 같은 문항명이 있어도 노션에서 열이 합쳐지지 않게
 *   "[파트] 문항" 형식으로 이름 붙인다.
 *
 * 테이블별로 한 번씩만 조회해 메모리에서 합친다 (지원자 수만큼 쿼리가 늘지 않게).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicantCsvExportService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** 여러 값을 한 칸에 넣을 때 구분자 (노션 다중 선택 가져오기가 쉼표로 나눔) */
    private static final String MULTI_VALUE_DELIMITER = ", ";

    private static final List<String> BASE_HEADER = List.of(
            "이름", "전화번호", "이메일", "학번", "학과", "학년", "이수 학기", "학적", "지원 경로", "지원 파트",
            "포탈 캡처 파일", "제출 일시", "제출 상태", "면접 가능 시간", "확정 면접 일시", "확정 면접 장소",
            "서류 결과", "면접 결과");

    private final CurrentRoundFinder currentRoundFinder;
    private final ApplicantAdminService applicantAdminService;
    private final ApplicationRepository applicationRepository;
    private final ResultRepository resultRepository;
    private final InterviewAnswerRepository interviewAnswerRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final RoundPartRepository roundPartRepository;
    private final PartQuestionLoader partQuestionLoader;
    private final RecruitmentFileStorage recruitmentFileStorage;

    public CsvFile export(ApplicantSearchCondition condition, Long roundId) {
        Round round = currentRoundFinder.findOrCurrent(roundId);

        // 목록과 같은 필터를 적용하고, 지원서를 낸 지원자만 남긴다 (작성 중·미제출은 지원서가 없어 내보낼 내용이 없음)
        List<ApplicantSummaryResponse> targets = applicantAdminService.getApplicants(condition, round.getId()).stream()
                .filter(summary -> summary.applicationId() != null)
                .toList();

        Map<Long, Application> applicationById = applicationRepository.findAllByRoundPart_Round(round).stream()
                .collect(Collectors.toMap(Application::getId, Function.identity()));
        List<Application> applications = targets.stream()
                .map(summary -> applicationById.get(summary.applicationId()))
                .filter(Objects::nonNull)
                .toList();

        List<QuestionColumn> questionColumns = questionColumns(round, condition.roundPartIds());
        Map<Long, Map<Long, String>> answersByApplicationId = answersByApplicationId(applications);
        Map<Long, Result> resultByApplicationId = applications.isEmpty() ? Map.of()
                : resultRepository.findAllByApplicationIn(applications).stream()
                        .collect(Collectors.toMap(result -> result.getApplication().getId(),
                                Function.identity(), (first, second) -> first));
        Map<Long, String> interviewTimesByApplicantId = interviewTimesByApplicantId(round);

        List<String> header = new ArrayList<>(BASE_HEADER);
        header.addAll(uniqueHeaders(questionColumns));

        List<List<String>> rows = targets.stream()
                .filter(summary -> applicationById.containsKey(summary.applicationId()))
                .map(summary -> {
                    Application application = applicationById.get(summary.applicationId());
                    return row(summary, application, resultByApplicationId.get(application.getId()),
                            interviewTimesByApplicantId.get(summary.applicantId()),
                            answersByApplicationId.getOrDefault(application.getId(), Map.of()), questionColumns);
                })
                .toList();

        String date = LocalDate.now().format(FILE_DATE);
        return new CsvFile(fileName(round, date), asciiFileName(round, date), CsvWriter.write(header, rows));
    }

    private List<String> row(ApplicantSummaryResponse summary, Application application, Result result,
                             String interviewTimes, Map<Long, String> answerByQuestionId,
                             List<QuestionColumn> questionColumns) {
        List<String> cells = new ArrayList<>(Arrays.asList(
                summary.name(),
                formatPhone(summary.phone()),
                summary.email(),
                application.getStudentNumber(),
                application.getDepartment(),
                application.getGrade() == null ? null : application.getGrade().getLabel(),
                application.getSemester() == null ? null : String.valueOf(application.getSemester()),
                application.getEnrollment() == null ? null : application.getEnrollment().getLabel(),
                application.getSource() == null ? null : application.getSource().getLabel(),
                summary.part(),
                toFileLink(application.getCapInfo()),
                format(application.getSubmitAt()),
                summary.submitStatus() == null ? null : summary.submitStatus().getLabel(),
                interviewTimes,
                result == null ? null : format(result.getFixedInterviewDate()),
                result == null ? null : result.getFixedInterviewSpot(),
                label(summary.documentResult()),
                label(summary.finalResult())));

        Long roundPartId = application.getRoundPart() == null ? null : application.getRoundPart().getId();
        for (QuestionColumn column : questionColumns) {
            // 다른 파트 문항은 빈칸
            if (!column.roundPartId().equals(roundPartId)) {
                cells.add(null);
                continue;
            }
            String answer = answerByQuestionId.get(column.questionId());
            cells.add(column.file() ? toFileLink(answer) : column.toCell(answer));
        }
        return cells;
    }

    /** 파트 필터가 있으면 그 파트들, 없으면 회차 전체 파트의 문항 (파트는 만든 순, 문항은 노출 순) */
    private List<QuestionColumn> questionColumns(Round round, List<Long> roundPartIds) {
        Set<Long> partFilter = roundPartIds == null || roundPartIds.isEmpty() ? null : new HashSet<>(roundPartIds);
        List<QuestionColumn> columns = new ArrayList<>();
        for (RoundPart roundPart : roundPartRepository.findAllByRoundOrderByIdAsc(round)) {
            if (partFilter != null && !partFilter.contains(roundPart.getId())) {
                continue;
            }
            for (PartQuestion partQuestion : partQuestionLoader.load(roundPart)) {
                columns.add(QuestionColumn.of(roundPart, partQuestion));
            }
        }
        return columns;
    }

    /** 지원서 id → (문항 id → 저장된 답) */
    private Map<Long, Map<Long, String>> answersByApplicationId(List<Application> applications) {
        if (applications.isEmpty()) {
            return Map.of();
        }
        return interviewAnswerRepository.findAllByApplicationIn(applications).stream()
                .filter(answer -> answer.getInterviewQuestion() != null && answer.getApplication() != null)
                .collect(Collectors.groupingBy(answer -> answer.getApplication().getId(),
                        Collectors.toMap(answer -> answer.getInterviewQuestion().getId(),
                                InterviewAnswer::getAnswer, (first, second) -> first)));
    }

    /** 지원자 id → "2027-03-14 10:00-13:00, 2027-03-15 16:00-18:00" (일시 순, 칸 끝 시각은 상세 조회와 같은 규칙) */
    private Map<Long, String> interviewTimesByApplicantId(Round round) {
        return applicantInterviewTimeRepository.findAllByInterviewTime_Round(round).stream()
                .filter(picked -> picked.getApplicant() != null && picked.getInterviewTime() != null)
                .collect(Collectors.groupingBy(picked -> picked.getApplicant().getId(),
                        Collectors.collectingAndThen(Collectors.toList(), picked -> picked.stream()
                                .map(ApplicantInterviewTime::getInterviewTime)
                                .sorted(Comparator.comparing(InterviewTime::getInterviewDate))
                                .map(time -> formatSlot(time, round))
                                .collect(Collectors.joining(MULTI_VALUE_DELIMITER)))));
    }

    private String formatSlot(InterviewTime time, Round round) {
        LocalDateTime start = time.getInterviewDate();
        TimeSlot slot = TimeSlot.of(null, start.toLocalTime(), round.getInterviewTimeSetting().getSlotHours(), round.getInterviewTimeSetting().getDailyEndTime());
        String range = slot.getEndTime() == null
                ? start.toLocalTime().format(TIME)
                : start.toLocalTime().format(TIME) + "-" + slot.getEndTime().format(TIME);
        return start.toLocalDate().format(DATE) + " " + range;
    }

    /** 문항명이 같은 열(같은 파트에 같은 질문)이 있으면 뒤에 " (2)", " (3)"을 붙여 열 이름을 겹치지 않게 한다 */
    private static List<String> uniqueHeaders(List<QuestionColumn> columns) {
        Set<String> used = new HashSet<>(BASE_HEADER);
        List<String> headers = new ArrayList<>();
        for (QuestionColumn column : columns) {
            String header = column.header();
            int suffix = 2;
            while (!used.add(header)) {
                header = column.header() + " (" + suffix++ + ")";
            }
            headers.add(header);
        }
        return headers;
    }

    /** 예: 14기_지원서_20270310.csv (기수가 없는 예전 회차면 회차 id) */
    private static String fileName(Round round, String date) {
        String roundName = round.getName() == null ? "회차" + round.getId() : round.getName();
        return roundName + "_지원서_" + date + ".csv";
    }

    /** 한글 파일명을 못 읽는 클라이언트용 영문 파일명. 예: applications_14_20270310.csv */
    private static String asciiFileName(Round round, String date) {
        String roundName = round.getGeneration() == null
                ? "round" + round.getId()
                : String.valueOf(round.getGeneration().getNumber());
        return "applications_" + roundName + "_" + date + ".csv";
    }

    /**
     * 01012345678 → 010-1234-5678 (10자리는 010-123-4567).
     * 숫자만 있으면 엑셀이 숫자로 읽어 앞의 0을 지우므로, 하이픈을 넣어 문자열로 읽히게 한다 (노션에도 그대로 보임).
     * 형식이 다른 값은 그대로 둔다.
     */
    static String formatPhone(String phone) {
        if (phone == null || !phone.matches("\\d{10,11}")) {
            return phone;
        }
        int middleEnd = phone.length() - 4;
        return phone.substring(0, 3) + "-" + phone.substring(3, middleEnd) + "-" + phone.substring(middleEnd);
    }

    /**
     * 업로드 파일(포탈 캡처, 파일 문항 답변)은 저장된 S3 키 대신 눌러서 바로 열 수 있는 열람 주소로 넣는다.
     * 버킷이 비공개라 키만으로는 열 수 없다. 주소는 CSV_VIEW_URL_TTL(7일) 뒤 만료된다.
     * 리크루팅 파일 키가 아닌 값(예전 데이터 등)은 그대로 둔다.
     */
    private String toFileLink(String value) {
        if (!recruitmentFileStorage.isRecruitmentKey(value)) {
            return value;
        }
        return recruitmentFileStorage.createViewUrl(value, RecruitmentFileStorage.CSV_VIEW_URL_TTL).toString();
    }

    private static String format(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.format(DATE_TIME);
    }

    private static String label(ApplicationResult result) {
        return result == null ? null : result.getLabel();
    }

    /** 다운로드할 CSV (한글 파일명, 영문 파일명, 내용) */
    public record CsvFile(String fileName, String asciiFileName, byte[] content) {
    }

    /** 2단계 문항 열 하나 */
    private record QuestionColumn(Long roundPartId, Long questionId, String header, List<Options> choices,
                                  boolean choice, boolean file) {

        static QuestionColumn of(RoundPart roundPart, PartQuestion partQuestion) {
            String question = partQuestion.isChoice()
                    ? partQuestion.option().getQuestion()
                    : partQuestion.script().getQuestion();
            // 열 이름은 한 줄로 (질문에 줄바꿈이 있으면 노션 속성명이 깨지므로 공백으로)
            String header = "[" + roundPart.getPart() + "] " + (question == null ? "" : question.strip().replaceAll("\\s+", " "));
            return new QuestionColumn(roundPart.getId(), partQuestion.question().getId(), header,
                    partQuestion.choices(), partQuestion.isChoice(), partQuestion.type() == QuestionType.FILE);
        }

        /** 객관식은 저장된 보기 id("21,23")를 보기 내용으로 풀어 쉼표로 잇는다 (지금 문항에 없는 id는 건너뜀) */
        String toCell(String answer) {
            if (!choice || answer == null || answer.isBlank()) {
                return answer;
            }
            Map<Long, String> labelById = choices.stream()
                    .collect(Collectors.toMap(Options::getId, Options::getField, (first, second) -> first));
            return Arrays.stream(answer.split(","))
                    .map(String::strip)
                    .filter(id -> id.matches("\\d+"))
                    .map(Long::valueOf)
                    .map(labelById::get)
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining(MULTI_VALUE_DELIMITER));
        }
    }
}
