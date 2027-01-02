package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantSubmitStatus;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationSource;
import com.example.cau_likelion_spring.recruitment.domain.EnrollmentStatus;
import com.example.cau_likelion_spring.recruitment.domain.Grade;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.InterviewOption;
import com.example.cau_likelion_spring.recruitment.domain.InterviewQuestion;
import com.example.cau_likelion_spring.recruitment.domain.InterviewScript;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Options;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.domain.Result;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSearchCondition;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSummaryResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundPartRepository;
import com.example.cau_likelion_spring.recruitment.service.ApplicantCsvExportService.CsvFile;
import com.example.cau_likelion_spring.recruitment.service.PartQuestionLoader.PartQuestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApplicantCsvExportServiceTest {

    private static final ApplicantSearchCondition NO_FILTER = new ApplicantSearchCondition(null, null, null, null);

    @Mock private CurrentRoundFinder currentRoundFinder;
    @Mock private ApplicantAdminService applicantAdminService;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private ResultRepository resultRepository;
    @Mock private InterviewAnswerRepository interviewAnswerRepository;
    @Mock private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    @Mock private RoundPartRepository roundPartRepository;
    @Mock private PartQuestionLoader partQuestionLoader;
    @Mock private RecruitmentFileStorage recruitmentFileStorage;

    @InjectMocks
    private ApplicantCsvExportService service;

    private Round round;
    private RoundPart backend;
    private RoundPart frontend;
    private Applicant kim;
    private Applicant lee;
    private Application kimApplication;
    private Application leeApplication;
    private InterviewQuestion backendMotivation;
    private InterviewQuestion backendSkills;
    private InterviewQuestion frontendMotivation;

    @BeforeEach
    void setUp() {
        round = Round.builder().build();
        ReflectionTestUtils.setField(round, "id", 1L);
        round.updateInterviewTimeSetting(LocalDate.of(2027, 3, 14), LocalDate.of(2027, 3, 15),
                LocalTime.of(10, 0), LocalTime.of(18, 0), 3);
        backend = part(5L, "백엔드");
        frontend = part(6L, "프론트엔드");

        kim = applicant(1L, "김멋사", "01011112222", "kim@cau.ac.kr");
        lee = applicant(2L, "이사자", "01033334444", "lee@cau.ac.kr");
        Applicant writing = applicant(3L, "작성중", "01055556666", "w@cau.ac.kr");
        kimApplication = application(10L, kim, backend, "20240001", LocalDateTime.of(2027, 3, 5, 14, 30));
        leeApplication = application(20L, lee, frontend, "20240002", LocalDateTime.of(2027, 3, 10, 0, 1));

        // 백엔드: 장문 + 객관식 복수 / 프론트: 같은 질문명의 장문 (파트 접두어로 열이 구분돼야 함)
        backendMotivation = question(100L, backend, QuestionType.LONG_TEXT);
        backendSkills = question(101L, backend, QuestionType.MULTIPLE_CHOICE);
        frontendMotivation = question(200L, frontend, QuestionType.LONG_TEXT);
        InterviewOption skillsOption = InterviewOption.builder().interviewQuestion(backendSkills).question("관심\n기술").build();
        ReflectionTestUtils.setField(skillsOption, "id", 50L);
        List<Options> skillChoices = List.of(choice(21L, skillsOption, "Spring"), choice(22L, skillsOption, "JPA"),
                choice(23L, skillsOption, "Docker"));

        given(currentRoundFinder.findOrCurrent(null)).willReturn(round);
        given(applicantAdminService.getApplicants(any(), any())).willReturn(List.of(
                summary(kim, kimApplication, ApplicantSubmitStatus.SUBMITTED, ApplicationResult.PASS, ApplicationResult.FAIL),
                summary(lee, leeApplication, ApplicantSubmitStatus.LATE_SUBMITTED, null, null),
                new ApplicantSummaryResponse(3L, null, writing.getName(), null, null, null, null,
                        writing.getEmail(), writing.getPhone(), ApplicantSubmitStatus.IN_PROGRESS, null, null, null, null, null)));
        given(applicationRepository.findAllByRoundPart_Round(round)).willReturn(List.of(kimApplication, leeApplication));
        given(roundPartRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(backend, frontend));
        given(partQuestionLoader.load(backend)).willReturn(List.of(
                new PartQuestion(backendMotivation, script(backendMotivation, "지원 동기"), null, List.of()),
                new PartQuestion(backendSkills, null, skillsOption, skillChoices)));
        given(partQuestionLoader.load(frontend)).willReturn(List.of(
                new PartQuestion(frontendMotivation, script(frontendMotivation, "지원 동기"), null, List.of())));
        given(interviewAnswerRepository.findAllByApplicationIn(anyList())).willReturn(List.of(
                answer(backendMotivation, kimApplication, "열심히, \"정말\" 하겠습니다.\n감사합니다."),
                answer(backendSkills, kimApplication, "23,21"),
                answer(frontendMotivation, leeApplication, "프론트 동기")));
        given(resultRepository.findAllByApplicationIn(anyList())).willReturn(List.of(Result.builder()
                .application(kimApplication).applicant(kim)
                .documentResult(ApplicationResult.PASS).finalResult(ApplicationResult.FAIL)
                .fixedInterviewDate(LocalDateTime.of(2027, 3, 14, 10, 15)).fixedInterviewSpot("310관 101호")
                .build()));
        // 김멋사가 고른 시간: 저장 순서와 상관없이 일시 순, 마지막 칸은 하루 종료 시각(18시)에서 끊김
        given(applicantInterviewTimeRepository.findAllByInterviewTime_Round(round)).willReturn(List.of(
                pick(kim, time(2L, LocalDateTime.of(2027, 3, 15, 16, 0))),
                pick(kim, time(1L, LocalDateTime.of(2027, 3, 14, 10, 0)))));
    }

    @Test
    void 지원서를_낸_지원자만_한_행씩_기본정보_면접_결과_2단계_답변을_담는다() {
        CsvFile file = service.export(NO_FILTER, null);
        List<List<String>> csv = parse(file.content());

        List<String> header = csv.get(0);
        assertThat(header).startsWith("이름", "전화번호", "이메일", "학번", "학과", "학년", "이수 학기", "학적", "지원 경로",
                "지원 파트", "포탈 캡처 파일", "제출 일시", "제출 상태", "면접 가능 시간", "확정 면접 일시", "확정 면접 장소",
                "서류 결과", "면접 결과");
        // 2단계 문항: 파트 순 → 노출 순, 같은 질문명이라도 파트 접두어로 구분, 줄바꿈은 공백으로
        assertThat(header).endsWith("[백엔드] 지원 동기", "[백엔드] 관심 기술", "[프론트엔드] 지원 동기");

        // 작성 중 지원자는 제외 → 헤더 + 2행
        assertThat(csv).hasSize(3);

        List<String> kimRow = csv.get(1);
        assertThat(kimRow.subList(0, 18)).containsExactly(
                "김멋사", "010-1111-2222", "kim@cau.ac.kr", "20240001", "소프트웨어학부", "2학년", "3", "재학", "인스타그램",
                "백엔드", "https://bucket/cap.png", "2027-03-05 14:30", "정상 제출",
                "2027-03-14 10:00-13:00, 2027-03-15 16:00-18:00", "2027-03-14 10:15", "310관 101호", "합격", "불합격");
        // 장문의 쉼표·따옴표·줄바꿈 보존, 객관식은 보기 내용으로, 다른 파트 문항은 빈칸
        assertThat(kimRow.subList(18, 21)).containsExactly(
                "열심히, \"정말\" 하겠습니다.\n감사합니다.", "Docker, Spring", "");

        List<String> leeRow = csv.get(2);
        assertThat(leeRow.get(0)).isEqualTo("이사자");
        assertThat(leeRow.get(12)).isEqualTo("지각 제출");
        assertThat(leeRow.get(13)).isEmpty(); // 고른 면접 시간 없음
        assertThat(leeRow.subList(16, 21)).containsExactly("", "", "", "", "프론트 동기");
    }

    @Test
    void 업로드_파일은_S3_키_대신_7일짜리_열람_주소로_넣는다() throws Exception {
        String captureKey = "recruitment/1/1/uuid/cap.png";
        String portfolioKey = "recruitment/1/2/uuid/portfolio.pdf";
        ReflectionTestUtils.setField(kimApplication, "capInfo", captureKey);
        InterviewQuestion frontendPortfolio = question(201L, frontend, QuestionType.FILE);
        given(partQuestionLoader.load(frontend)).willReturn(List.of(
                new PartQuestion(frontendMotivation, script(frontendMotivation, "지원 동기"), null, List.of()),
                new PartQuestion(frontendPortfolio, script(frontendPortfolio, "포트폴리오"), null, List.of())));
        given(interviewAnswerRepository.findAllByApplicationIn(anyList())).willReturn(List.of(
                answer(frontendMotivation, leeApplication, "프론트 동기"),
                answer(frontendPortfolio, leeApplication, portfolioKey)));
        given(recruitmentFileStorage.isRecruitmentKey(captureKey)).willReturn(true);
        given(recruitmentFileStorage.isRecruitmentKey(portfolioKey)).willReturn(true);
        given(recruitmentFileStorage.createViewUrl(captureKey, RecruitmentFileStorage.CSV_VIEW_URL_TTL))
                .willReturn(new java.net.URL("https://s3.example/cap.png?X-Amz-Expires=604800"));
        given(recruitmentFileStorage.createViewUrl(portfolioKey, RecruitmentFileStorage.CSV_VIEW_URL_TTL))
                .willReturn(new java.net.URL("https://s3.example/portfolio.pdf?X-Amz-Expires=604800"));

        List<List<String>> csv = parse(service.export(NO_FILTER, null).content());

        assertThat(csv.get(0)).endsWith("[프론트엔드] 지원 동기", "[프론트엔드] 포트폴리오");
        assertThat(csv.get(1).get(10)).isEqualTo("https://s3.example/cap.png?X-Amz-Expires=604800");
        assertThat(csv.get(2).get(10)).isEqualTo("https://bucket/cap.png"); // 리크루팅 키가 아닌 값은 그대로
        assertThat(csv.get(2).get(21)).isEqualTo("https://s3.example/portfolio.pdf?X-Amz-Expires=604800");
        assertThat(RecruitmentFileStorage.CSV_VIEW_URL_TTL).isEqualTo(java.time.Duration.ofDays(7));
    }

    @Test
    void 파트_필터가_있으면_그_파트의_문항_열만_둔다() {
        ApplicantSearchCondition backendOnly = new ApplicantSearchCondition(null, List.of(5L), null, null);
        given(applicantAdminService.getApplicants(backendOnly, 1L)).willReturn(List.of(
                summary(kim, kimApplication, ApplicantSubmitStatus.SUBMITTED, null, null)));

        List<List<String>> csv = parse(service.export(backendOnly, null).content());

        assertThat(csv.get(0)).endsWith("면접 결과", "[백엔드] 지원 동기", "[백엔드] 관심 기술");
        assertThat(csv.get(0)).doesNotContain("[프론트엔드] 지원 동기");
        assertThat(csv).hasSize(2);
    }

    @Test
    void 대상이_없으면_열_이름만_있는_파일을_준다() {
        given(applicantAdminService.getApplicants(any(), any())).willReturn(List.of());

        List<List<String>> csv = parse(service.export(NO_FILTER, null).content());

        assertThat(csv).hasSize(1);
        assertThat(csv.get(0)).contains("이름", "[백엔드] 지원 동기");
    }

    @Test
    void UTF8_BOM으로_시작하고_한글_영문_파일명에_회차와_날짜가_들어간다() {
        CsvFile file = service.export(NO_FILTER, null);

        assertThat(new String(file.content(), StandardCharsets.UTF_8)).startsWith("﻿\"이름\"");
        // 기수가 연결되지 않은 회차라 회차 id로 표시
        assertThat(file.fileName()).matches("회차1_지원서_\\d{8}\\.csv");
        assertThat(file.asciiFileName()).matches("applications_round1_\\d{8}\\.csv");
    }

    // ===== 픽스처 =====

    private RoundPart part(Long id, String name) {
        RoundPart roundPart = RoundPart.builder().round(round).part(name).headCount(10).build();
        ReflectionTestUtils.setField(roundPart, "id", id);
        return roundPart;
    }

    @Test
    void 전화번호는_엑셀에서_앞자리_0이_빠지지_않게_하이픈을_넣는다() {
        assertThat(ApplicantCsvExportService.formatPhone("01012345678")).isEqualTo("010-1234-5678");
        assertThat(ApplicantCsvExportService.formatPhone("0111234567")).isEqualTo("011-123-4567");
        assertThat(ApplicantCsvExportService.formatPhone("010-1234-5678")).isEqualTo("010-1234-5678");
        assertThat(ApplicantCsvExportService.formatPhone(null)).isNull();
    }

    private Applicant applicant(Long id, String name, String phone, String email) {
        Applicant applicant = Applicant.builder().round(round).name(name).phone(phone).email(email).build();
        ReflectionTestUtils.setField(applicant, "id", id);
        return applicant;
    }

    private Application application(Long id, Applicant applicant, RoundPart roundPart, String studentNumber,
                                    LocalDateTime submitAt) {
        Application application = Application.builder()
                .applicant(applicant).roundPart(roundPart).studentNumber(studentNumber).department("소프트웨어학부")
                .grade(Grade.SECOND).semester(3).enrollment(EnrollmentStatus.ENROLLED)
                .source(ApplicationSource.INSTAGRAM).capInfo("https://bucket/cap.png").submitAt(submitAt)
                .build();
        ReflectionTestUtils.setField(application, "id", id);
        return application;
    }

    private ApplicantSummaryResponse summary(Applicant applicant, Application application, ApplicantSubmitStatus status,
                                             ApplicationResult documentResult, ApplicationResult finalResult) {
        return new ApplicantSummaryResponse(applicant.getId(), application.getId(), applicant.getName(),
                application.getStudentNumber(), application.getDepartment(), application.getRoundPart().getId(),
                application.getRoundPart().getPart(), applicant.getEmail(), applicant.getPhone(), status,
                application.getSubmitAt(), documentResult, finalResult, null, null);
    }

    private InterviewQuestion question(Long id, RoundPart roundPart, QuestionType type) {
        InterviewQuestion question = InterviewQuestion.builder().round(round).roundPart(roundPart).type(type).required(true).build();
        ReflectionTestUtils.setField(question, "id", id);
        return question;
    }

    private InterviewScript script(InterviewQuestion question, String text) {
        return InterviewScript.builder().interviewQuestion(question).question(text).build();
    }

    private Options choice(Long id, InterviewOption option, String field) {
        Options choice = Options.builder().interviewOption(option).field(field).build();
        ReflectionTestUtils.setField(choice, "id", id);
        return choice;
    }

    private InterviewAnswer answer(InterviewQuestion question, Application application, String text) {
        return InterviewAnswer.builder().interviewQuestion(question).application(application).answer(text).build();
    }

    private InterviewTime time(Long id, LocalDateTime at) {
        InterviewTime time = InterviewTime.builder().round(round).interviewDate(at).build();
        ReflectionTestUtils.setField(time, "id", id);
        return time;
    }

    private ApplicantInterviewTime pick(Applicant applicant, InterviewTime time) {
        return ApplicantInterviewTime.builder().applicant(applicant).interviewTime(time).build();
    }

    /** 테스트용 RFC 4180 파서 (BOM 제거, 따옴표 안의 쉼표·줄바꿈·"" 처리) */
    private static List<List<String>> parse(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\r') {
                // CRLF의 CR은 건너뜀
            } else if (c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        return rows;
    }
}
