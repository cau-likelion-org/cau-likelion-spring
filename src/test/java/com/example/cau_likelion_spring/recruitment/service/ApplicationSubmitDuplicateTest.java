package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.ApplicationRequest;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundPartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 같은 지원자가 거의 동시에 두 번 제출해서 ① 조회 검사를 둘 다 통과한 경우,
 * 늦게 저장한 쪽이 applicant_id 유니크에 걸렸을 때의 처리를 확인한다.
 */
@ExtendWith(MockitoExtension.class)
class ApplicationSubmitDuplicateTest {

    private static final String TMP_DIRECTORY = "recruitment/tmp/1/7/";
    private static final String CAPTURE_KEY = TMP_DIRECTORY + "0f8fad5b-d9cb-469f-a165-70867728950e/cap.png";

    @Mock private ApplicationRepository applicationRepository;
    @Mock private RoundPartRepository roundPartRepository;
    @Mock private ApplicantRepository applicantRepository;
    @Mock private InterviewTimeRepository interviewTimeRepository;
    @Mock private ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    @Mock private InterviewAnswerRepository interviewAnswerRepository;
    @Mock private CurrentRoundFinder currentRoundFinder;
    @Mock private PartQuestionLoader partQuestionLoader;
    @Mock private AnswerValidator answerValidator;
    @Mock private RecruitmentFileStorage recruitmentFileStorage;
    @Mock private UploadRateLimiter uploadRateLimiter;
    @Mock private PlatformTransactionManager transactionManager;

    private ApplicationService applicationService;

    @BeforeEach
    void setUp() {
        given(transactionManager.getTransaction(any())).willReturn(new SimpleTransactionStatus());
        applicationService = new ApplicationService(applicationRepository, roundPartRepository, applicantRepository,
                interviewTimeRepository, applicantInterviewTimeRepository, interviewAnswerRepository,
                currentRoundFinder, partQuestionLoader, answerValidator, recruitmentFileStorage,
                new TransactionTemplate(transactionManager), uploadRateLimiter);

        LocalDateTime now = LocalDateTime.now();
        Round round = Round.builder().applyStartAt(now.minusDays(1)).applyEndAt(now.plusDays(1)).build();
        ReflectionTestUtils.setField(round, "id", 1L);
        Applicant applicant = Applicant.builder().round(round).email("applicant@cau.ac.kr").build();
        ReflectionTestUtils.setField(applicant, "id", 7L);

        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        given(currentRoundFinder.find()).willReturn(round);
        given(recruitmentFileStorage.tmpDirectory(1L, 7L)).willReturn(TMP_DIRECTORY);
        given(recruitmentFileStorage.getFileInfo(CAPTURE_KEY))
                .willReturn(Optional.of(new RecruitmentFileStorage.FileInfo(1024L, "image/png")));
        given(recruitmentFileStorage.toFinalKey(CAPTURE_KEY)).willReturn("recruitment/1/7/0f8fad5b/cap.png");
    }

    @Test
    void 같은_지원자의_두_번째_저장이_유니크에_걸리면_이미_지원했다는_에러를_준다() {
        given(applicationRepository.save(any(Application.class))).willThrow(violation(
                "Duplicate entry '7' for key 'recruitment_application." + Application.UK_APPLICANT + "'"));

        assertThatThrownBy(() -> applicationService.submit(7L, request()))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.RECRUITMENT_ALREADY_APPLIED);
    }

    @Test
    void 중복_제출로_실패해도_복사한_파일은_먼저_저장된_지원서의_것이라_지우지_않는다() {
        given(applicationRepository.save(any(Application.class))).willThrow(violation(
                "Duplicate entry '7' for key 'recruitment_application." + Application.UK_APPLICANT + "'"));

        assertThatThrownBy(() -> applicationService.submit(7L, request()))
                .isInstanceOf(CustomException.class);

        verify(recruitmentFileStorage, never()).delete(anyString());
        verify(recruitmentFileStorage, never()).deleteQuietly(anyString());
    }

    @Test
    void 다른_제약_위반은_그대로_던진다() {
        given(applicationRepository.save(any(Application.class)))
                .willThrow(violation("Data too long for column 'department' at row 1"));

        assertThatThrownBy(() -> applicationService.submit(7L, request()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static DataIntegrityViolationException violation(String message) {
        return new DataIntegrityViolationException("could not execute statement",
                new SQLIntegrityConstraintViolationException(message));
    }

    private static ApplicationRequest request() {
        ApplicationRequest request = new ApplicationRequest();
        ReflectionTestUtils.setField(request, "roundPartId", 3L);
        ReflectionTestUtils.setField(request, "studentNumber", "20231234");
        ReflectionTestUtils.setField(request, "capInfo", CAPTURE_KEY);
        ReflectionTestUtils.setField(request, "interviewTimeIds", List.of());
        ReflectionTestUtils.setField(request, "answers", List.of());
        return request;
    }
}
