package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.global.util.S3Uploader;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.InterviewQuestion;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** ApplicantAdminService 지원자 삭제 */
@ExtendWith(MockitoExtension.class)
class ApplicantDeleteTest {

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
    private CurrentRoundFinder currentRoundFinder;

    @Mock
    private S3Uploader s3Uploader;

    @InjectMocks
    private ApplicantAdminService service;

    private Round round;
    private Applicant applicant;

    @BeforeEach
    void setUp() {
        round = Round.builder().build();
        ReflectionTestUtils.setField(round, "id", 1L);
        applicant = Applicant.builder().round(round).name("홍길동").email("a@cau.ac.kr").build();
        ReflectionTestUtils.setField(applicant, "id", 7L);
        given(currentRoundFinder.find()).willReturn(round);
    }

    @Test
    void 결과_답변_면접시간_지원서_계정_순으로_지우고_올린_파일도_지운다() {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        Application application = Application.builder().applicant(applicant).capInfo("https://bucket/cap.png").build();
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)).willReturn(Optional.of(application));
        given(interviewAnswerRepository.findAllByApplication(application)).willReturn(List.of(
                answer(QuestionType.FILE, "https://bucket/portfolio.pdf"),
                answer(QuestionType.LINK, "https://github.com/me"),        // 링크는 우리 파일이 아니므로 지우지 않음
                answer(QuestionType.LONG_TEXT, "열심히 하겠습니다.")));
        given(s3Uploader.isBucketUrl("https://bucket/cap.png")).willReturn(true);
        given(s3Uploader.isBucketUrl("https://bucket/portfolio.pdf")).willReturn(true);

        service.deleteApplicant(7L);

        InOrder order = inOrder(resultRepository, interviewAnswerRepository, applicantInterviewTimeRepository,
                applicationRepository, applicantRepository, s3Uploader);
        order.verify(resultRepository).deleteAllByApplicant(applicant);
        order.verify(interviewAnswerRepository).deleteAllByApplicant(applicant);
        order.verify(applicantInterviewTimeRepository).deleteAllByApplicant(applicant);
        order.verify(applicationRepository).deleteAllByApplicant(applicant);
        order.verify(applicantRepository).deleteById(7L);
        order.verify(s3Uploader).deleteByUrl("https://bucket/cap.png");
        order.verify(s3Uploader).deleteByUrl("https://bucket/portfolio.pdf");
        verify(s3Uploader, never()).deleteByUrl("https://github.com/me");
    }

    @Test
    void 우리_버킷_URL이_아닌_파일_주소는_지우지_않는다() {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        Application application = Application.builder().applicant(applicant).capInfo("https://other.com/project/a.png").build();
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)).willReturn(Optional.of(application));
        given(interviewAnswerRepository.findAllByApplication(application)).willReturn(List.of());
        given(s3Uploader.isBucketUrl("https://other.com/project/a.png")).willReturn(false);

        service.deleteApplicant(7L);

        verify(applicantRepository).deleteById(7L);
        verify(s3Uploader, never()).deleteByUrl(any());
    }

    @Test
    void 지원서를_내지_않은_계정도_지우고_지울_파일은_없다() {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
        given(applicationRepository.findByApplicantAndRoundPart_Round(applicant, round)).willReturn(Optional.empty());

        service.deleteApplicant(7L);

        verify(applicantRepository).deleteById(7L);
        verifyNoInteractions(s3Uploader);
    }

    @Test
    void 다른_회차_지원자면_404이고_아무것도_지우지_않는다() {
        Round otherRound = Round.builder().build();
        ReflectionTestUtils.setField(otherRound, "id", 2L);
        given(applicantRepository.findById(8L)).willReturn(Optional.of(Applicant.builder().round(otherRound).build()));

        assertThatThrownBy(() -> service.deleteApplicant(8L))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND);
        verify(resultRepository, never()).deleteAllByApplicant(any());
        verify(applicantRepository, never()).deleteById(anyLong());
        verifyNoInteractions(s3Uploader);
    }

    private InterviewAnswer answer(QuestionType type, String value) {
        InterviewQuestion question = InterviewQuestion.builder().type(type).build();
        return InterviewAnswer.builder().interviewQuestion(question).answer(value).build();
    }
}
