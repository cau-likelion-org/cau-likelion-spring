package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Application;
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
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantDetailResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;

/** ApplicantAdminService 지원자 상세 조회 */
@ExtendWith(MockitoExtension.class)
class ApplicantDetailTest {

    private static final String CAPTURE_KEY = "recruitment/1/7/0f8c2a3e-1b2c-4d5e-8f90-123456789abc/포탈캡처.png";
    private static final String PORTFOLIO_KEY = "recruitment/1/7/9a8b7c6d-1b2c-4d5e-8f90-123456789abc/홍길동_포트폴리오.pdf";
    private static final String CAPTURE_VIEW_URL = "https://bucket.s3.amazonaws.com/recruitment/1/7/cap.png?X-Amz-Signature=a";
    private static final String PORTFOLIO_VIEW_URL = "https://bucket.s3.amazonaws.com/recruitment/1/7/portfolio.pdf?X-Amz-Signature=b";
    private static final String LEGACY_URL = "https://bucket/cap.png";

    @Mock
    private ApplicantRepository applicantRepository;

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private ResultRepository resultRepository;

    @Mock
    private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;

    @Mock
    private InterviewAnswerRepository interviewAnswerRepository;

    @Mock
    private PartQuestionLoader partQuestionLoader;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @Mock
    private RecruitmentFileStorage recruitmentFileStorage;

    @InjectMocks
    private ApplicantAdminService service;

    private Round round;
    private RoundPart backend;
    private Applicant applicant;

    @BeforeEach
    void setUp() {
        round = Round.builder().build();
        ReflectionTestUtils.setField(round, "id", 1L);
        round.updateInterviewTimeSetting(LocalDate.of(2027, 3, 14), LocalDate.of(2027, 3, 15),
                LocalTime.of(10, 0), LocalTime.of(18, 0), 3);
        backend = RoundPart.builder().round(round).part("백엔드").headCount(10).build();
        ReflectionTestUtils.setField(backend, "id", 5L);
        applicant = Applicant.builder().round(round).name("홍길동").phone("010-1234-5678").email("a@cau.ac.kr").build();
        ReflectionTestUtils.setField(applicant, "id", 7L);
        lenient().when(currentRoundFinder.findOrCurrent(null)).thenReturn(round); // 지난 회차 조회 테스트는 쓰지 않음
    }

    @Test
    void 제출_내용과_고른_면접_시간_2단계_문항별_답변을_함께_반환한다() throws Exception {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        Application application = Application.builder()
                .applicant(applicant).roundPart(backend).studentNumber("20241234").department("소프트웨어학부")
                .grade(Grade.SECOND).semester(2).enrollment(EnrollmentStatus.ENROLLED)
                .source(ApplicationSource.INSTAGRAM).capInfo(CAPTURE_KEY).capInfoSize(245_760L)
                .submitAt(LocalDateTime.of(2027, 3, 5, 14, 30))
                .build();
        // 리크루팅 파일 키(포탈 캡처, 파일 문항 답변)는 10분짜리 열람 주소로 바꿔서 내려준다
        given(recruitmentFileStorage.isRecruitmentKey(CAPTURE_KEY)).willReturn(true);
        given(recruitmentFileStorage.isRecruitmentKey(PORTFOLIO_KEY)).willReturn(true);
        given(recruitmentFileStorage.createViewUrl(CAPTURE_KEY)).willReturn(URI.create(CAPTURE_VIEW_URL).toURL());
        given(recruitmentFileStorage.createViewUrl(PORTFOLIO_KEY)).willReturn(URI.create(PORTFOLIO_VIEW_URL).toURL());
        given(recruitmentFileStorage.fileNameOf(CAPTURE_KEY)).willReturn("포탈캡처.png");
        given(recruitmentFileStorage.fileNameOf(PORTFOLIO_KEY)).willReturn("홍길동_포트폴리오.pdf");
        ReflectionTestUtils.setField(application, "id", 30L);
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)).willReturn(Optional.of(application));

        // 면접 가능 시간: 저장 순서와 상관없이 일시 순, 마지막 칸은 하루 종료 시각에서 끊김
        given(applicantInterviewTimeRepository.findAllByApplicantAndInterviewTime_Round(applicant, round)).willReturn(List.of(
                pick(interviewTime(102L, LocalDateTime.of(2027, 3, 15, 10, 0))),
                pick(interviewTime(101L, LocalDateTime.of(2027, 3, 14, 16, 0)))));

        // 문항: 장문(답함), 객관식 복수(21, 23 고름), 링크(선택 문항, 답 안 함), 파일(답함)
        InterviewQuestion longText = question(10L, QuestionType.LONG_TEXT, true);
        InterviewQuestion multiple = question(11L, QuestionType.MULTIPLE_CHOICE, true);
        InterviewQuestion link = question(12L, QuestionType.LINK, false);
        InterviewQuestion file = question(13L, QuestionType.FILE, true);
        InterviewOption option = InterviewOption.builder().interviewQuestion(multiple).question("관심 기술").build();
        ReflectionTestUtils.setField(option, "id", 50L);
        List<Options> choices = List.of(choice(21L, option, "Spring"), choice(22L, option, "JPA"), choice(23L, option, "Docker"));
        given(partQuestionLoader.load(backend)).willReturn(List.of(
                new PartQuestionLoader.PartQuestion(longText, script(longText, "지원 동기"), null, List.of()),
                new PartQuestionLoader.PartQuestion(multiple, null, option, choices),
                new PartQuestionLoader.PartQuestion(link, script(link, "포트폴리오 링크"), null, List.of()),
                new PartQuestionLoader.PartQuestion(file, script(file, "포트폴리오 파일"), null, List.of())));
        given(interviewAnswerRepository.findAllByApplication(application)).willReturn(List.of(
                answer(longText, application, "열심히 하겠습니다."),
                answer(multiple, application, "23,21"),
                InterviewAnswer.builder().interviewQuestion(file).application(application)
                        .answer(PORTFOLIO_KEY).fileSize(1_048_576L).build()));

        ApplicantDetailResponse response = service.getApplicantDetail(7L, null);

        assertThat(response.applicationId()).isEqualTo(30L);
        assertThat(response.name()).isEqualTo("홍길동");
        assertThat(response.studentNumber()).isEqualTo("20241234");
        assertThat(response.grade()).isEqualTo(Grade.SECOND);
        assertThat(response.enrollment()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(response.source()).isEqualTo(ApplicationSource.INSTAGRAM);
        assertThat(response.part()).isEqualTo("백엔드");
        assertThat(response.capInfo()).isEqualTo(CAPTURE_VIEW_URL);
        assertThat(response.capInfoFileName()).isEqualTo("포탈캡처.png");
        assertThat(response.capInfoSize()).isEqualTo(245_760L);

        assertThat(response.interviewTimes()).extracting(InterviewTimesByDateResponse::getDate)
                .containsExactly(LocalDate.of(2027, 3, 14), LocalDate.of(2027, 3, 15));
        InterviewTimesByDateResponse.TimeSlot first = response.interviewTimes().get(0).getTimes().get(0);
        assertThat(first.getId()).isEqualTo(101L);
        assertThat(first.getEndTime()).isEqualTo(LocalTime.of(18, 0));

        assertThat(response.answers()).extracting(ApplicantDetailResponse.AnswerDetail::questionId)
                .containsExactly(10L, 11L, 12L, 13L);
        assertThat(response.answers().get(0).answer()).isEqualTo("열심히 하겠습니다.");
        assertThat(response.answers().get(0).question()).isEqualTo("지원 동기");
        assertThat(response.answers().get(1).answer()).isNull();
        assertThat(response.answers().get(1).question()).isEqualTo("관심 기술");
        assertThat(response.answers().get(1).selectedOptions())
                .extracting(ApplicantDetailResponse.SelectedOption::label).containsExactly("Docker", "Spring");
        assertThat(response.answers().get(2).answer()).isNull();
        assertThat(response.answers().get(2).required()).isFalse();
        assertThat(response.answers().get(2).selectedOptions()).isEmpty();
        assertThat(response.answers().get(3).answer()).isEqualTo(PORTFOLIO_VIEW_URL);
        assertThat(response.answers().get(3).fileName()).isEqualTo("홍길동_포트폴리오.pdf");
        assertThat(response.answers().get(0).fileName()).isNull();
        // 파일 크기는 제출 때 저장한 값. 파일 문항이 아니거나 답하지 않았으면 null
        assertThat(response.answers().get(3).fileSize()).isEqualTo(1_048_576L);
        assertThat(response.answers()).extracting(ApplicantDetailResponse.AnswerDetail::fileSize)
                .containsExactly(null, null, null, 1_048_576L);
    }

    @Test
    void 리크루팅_파일_키가_아닌_캡처_값은_그대로_내려준다() {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        Application application = Application.builder()
                .applicant(applicant).roundPart(backend).capInfo(LEGACY_URL).build();
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)).willReturn(Optional.of(application));
        given(recruitmentFileStorage.isRecruitmentKey(LEGACY_URL)).willReturn(false);
        given(applicantInterviewTimeRepository.findAllByApplicantAndInterviewTime_Round(applicant, round)).willReturn(List.of());
        given(partQuestionLoader.load(backend)).willReturn(List.of());
        given(interviewAnswerRepository.findAllByApplication(application)).willReturn(List.of());

        ApplicantDetailResponse response = service.getApplicantDetail(7L, null);

        assertThat(response.capInfo()).isEqualTo(LEGACY_URL);
        assertThat(response.capInfoFileName()).isNull();
        // 크기를 저장하기 전에 제출된 지원서는 크기가 없다
        assertThat(response.capInfoSize()).isNull();
    }

    @Test
    void 다른_회차_지원자면_404() {
        Round otherRound = Round.builder().build();
        ReflectionTestUtils.setField(otherRound, "id", 2L);
        Applicant other = Applicant.builder().round(otherRound).name("다른회차").build();
        given(applicantRepository.findById(8L)).willReturn(Optional.of(other));

        assertThatThrownBy(() -> service.getApplicantDetail(8L, null))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND);
    }

    @Test
    void roundId를_주면_지난_회차_지원자도_조회한다() {
        Round pastRound = Round.builder().build();
        ReflectionTestUtils.setField(pastRound, "id", 2L);
        Applicant past = Applicant.builder().round(pastRound).name("14기").build();
        ReflectionTestUtils.setField(past, "id", 8L);
        given(currentRoundFinder.findOrCurrent(2L)).willReturn(pastRound);
        given(applicantRepository.findById(8L)).willReturn(Optional.of(past));
        given(applicationRepository.findByApplicantAndRoundPart_Round(past, pastRound)).willReturn(Optional.empty());

        // 회차 소속 검사를 통과해 지원서 조회까지 간다 (지원서가 없으니 APPLICATION_NOT_FOUND)
        assertThatThrownBy(() -> service.getApplicantDetail(8L, 2L))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICATION_NOT_FOUND);
    }

    @Test
    void 지원서를_제출하지_않았으면_404() {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getApplicantDetail(7L, null))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICATION_NOT_FOUND);
    }

    private InterviewTime interviewTime(Long id, LocalDateTime at) {
        InterviewTime time = InterviewTime.builder().round(round).interviewDate(at).build();
        ReflectionTestUtils.setField(time, "id", id);
        return time;
    }

    private ApplicantInterviewTime pick(InterviewTime time) {
        return ApplicantInterviewTime.builder().applicant(applicant).interviewTime(time).build();
    }

    private InterviewQuestion question(Long id, QuestionType type, boolean required) {
        InterviewQuestion question = InterviewQuestion.builder()
                .roundPart(backend).round(round).type(type).required(required).build();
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

    private InterviewAnswer answer(InterviewQuestion question, Application application, String value) {
        return InterviewAnswer.builder().interviewQuestion(question).application(application).answer(value).build();
    }
}
