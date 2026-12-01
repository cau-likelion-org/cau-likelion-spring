package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 트랜잭션 동기화가 없는 단위 테스트에서는 S3 파일을 바로 지운다 (실제 실행에서는 커밋 후) */
@ExtendWith(MockitoExtension.class)
class ApplicantDataEraserTest {

    private static final String CAPTURE_KEY = "recruitment/14/7/cap.png";
    private static final String PORTFOLIO_KEY = "recruitment/14/7/portfolio.pdf";
    private static final String LEGACY_URL = "https://bucket/project/a.png";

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
    private RecruitmentFileStorage recruitmentFileStorage;

    @InjectMocks
    private ApplicantDataEraser eraser;

    @Test
    void 결과_답변_면접시간_지원서_계정_순으로_지우고_리크루팅_파일_키만_지운다() {
        Applicant submitted = applicant(7L);
        Applicant inProgress = applicant(8L);
        List<Applicant> applicants = List.of(submitted, inProgress);
        Application application = Application.builder().applicant(submitted).capInfo(CAPTURE_KEY).build();
        given(applicationRepository.findAllByApplicantIn(applicants)).willReturn(List.of(application));
        given(interviewAnswerRepository.findAnswersByApplicationInAndQuestionType(List.of(application), QuestionType.FILE))
                .willReturn(List.of(PORTFOLIO_KEY, LEGACY_URL));
        given(recruitmentFileStorage.isRecruitmentKey(CAPTURE_KEY)).willReturn(true);
        given(recruitmentFileStorage.isRecruitmentKey(PORTFOLIO_KEY)).willReturn(true);
        given(recruitmentFileStorage.isRecruitmentKey(LEGACY_URL)).willReturn(false);

        eraser.erase(applicants);

        InOrder order = inOrder(resultRepository, interviewAnswerRepository, applicantInterviewTimeRepository,
                applicationRepository, applicantRepository, recruitmentFileStorage);
        order.verify(resultRepository).deleteAllByApplicantIn(applicants);
        order.verify(interviewAnswerRepository).deleteAllByApplicantIn(applicants);
        order.verify(applicantInterviewTimeRepository).deleteAllByApplicantIn(applicants);
        order.verify(applicationRepository).deleteAllByApplicantIn(applicants);
        order.verify(applicantRepository).deleteAllByIdInBatch(List.of(7L, 8L));
        order.verify(recruitmentFileStorage).deleteQuietly(CAPTURE_KEY);
        order.verify(recruitmentFileStorage).deleteQuietly(PORTFOLIO_KEY);
        verify(recruitmentFileStorage, never()).deleteQuietly(LEGACY_URL);
    }

    @Test
    void 지원서가_없으면_계정만_지우고_파일은_건드리지_않는다() {
        List<Applicant> applicants = List.of(applicant(8L));
        given(applicationRepository.findAllByApplicantIn(applicants)).willReturn(List.of());

        eraser.erase(applicants);

        verify(applicantRepository).deleteAllByIdInBatch(List.of(8L));
        verify(interviewAnswerRepository, never()).findAnswersByApplicationInAndQuestionType(any(), any());
        verifyNoInteractions(recruitmentFileStorage);
    }

    @Test
    void 지울_지원자가_없으면_아무_쿼리도_하지_않는다() {
        eraser.erase(List.of());

        verifyNoInteractions(applicantRepository, applicationRepository, resultRepository,
                applicantInterviewTimeRepository, interviewAnswerRepository, recruitmentFileStorage);
    }

    private Applicant applicant(Long id) {
        Applicant applicant = Applicant.builder().name("지원자" + id).build();
        ReflectionTestUtils.setField(applicant, "id", id);
        return applicant;
    }
}
