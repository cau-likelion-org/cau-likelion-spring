package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.ApplyPeriod;
import com.example.cau_likelion_spring.recruitment.domain.InterviewQuestion;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.QuestionBulkSaveRequest;
import com.example.cau_likelion_spring.recruitment.dto.QuestionResponse;
import com.example.cau_likelion_spring.recruitment.dto.QuestionSaveRequest;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewOptionRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewQuestionRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewScriptRepository;
import com.example.cau_likelion_spring.recruitment.repository.OptionsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QuestionAdminServiceTest {

    @Mock
    private CurrentRoundFinder currentRoundFinder;
    @Mock
    private ApplicationRepository applicationRepository;
    @Mock
    private InterviewQuestionRepository interviewQuestionRepository;
    @Mock
    private InterviewScriptRepository interviewScriptRepository;
    @Mock
    private InterviewOptionRepository interviewOptionRepository;
    @Mock
    private OptionsRepository optionsRepository;
    @Mock
    private PartQuestionLoader partQuestionLoader;
    @Mock
    private QuestionService questionService;

    @InjectMocks
    private QuestionAdminService service;

    private Round round;
    private RoundPart roundPart;

    @BeforeEach
    void setUp() {
        round = Round.builder().build(); // 접수 시작일 미설정 = 수정 가능
        ReflectionTestUtils.setField(round, "id", 1L);
        roundPart = RoundPart.builder().round(round).part("백엔드").headCount(10).build();
        ReflectionTestUtils.setField(roundPart, "id", 2L);

        given(currentRoundFinder.find()).willReturn(round);
        given(currentRoundFinder.findRoundPart(round, 2L)).willReturn(roundPart);

        AtomicLong ids = new AtomicLong(100);
        given(interviewQuestionRepository.save(any(InterviewQuestion.class))).willAnswer(invocation -> {
            InterviewQuestion question = invocation.getArgument(0);
            ReflectionTestUtils.setField(question, "id", ids.incrementAndGet());
            return question;
        });
        given(interviewScriptRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
        given(interviewOptionRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
        given(optionsRepository.saveAll(anyList())).willAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void 기존_문항을_모두_지우고_요청_순서대로_새로_만든다() {
        InterviewQuestion old1 = existingQuestion(11L);
        InterviewQuestion old2 = existingQuestion(12L);
        given(interviewQuestionRepository.findAllByRoundPartOrderByIdAsc(roundPart)).willReturn(List.of(old1, old2));

        List<QuestionResponse> responses = service.saveQuestions(2L, new QuestionBulkSaveRequest(List.of(
                longText("지원 동기"),
                choice("관심 분야", List.of("웹", "앱")),
                link("깃허브"))));

        // 기존 문항: 내용·선택지 삭제 후 문항 삭제
        verify(optionsRepository).deleteAllByInterviewQuestion(old1);
        verify(optionsRepository).deleteAllByInterviewQuestion(old2);
        verify(interviewScriptRepository).deleteAllByInterviewQuestion(old1);
        verify(interviewQuestionRepository).deleteAll(List.of(old1, old2));

        // 새 문항: 요청 순서 = 노출 순서
        ArgumentCaptor<InterviewQuestion> saved = ArgumentCaptor.forClass(InterviewQuestion.class);
        verify(interviewQuestionRepository, times(3)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(InterviewQuestion::getSequence).containsExactly(1, 2, 3);
        assertThat(saved.getAllValues()).extracting(InterviewQuestion::getType)
                .containsExactly(QuestionType.LONG_TEXT, QuestionType.SINGLE_CHOICE, QuestionType.LINK);

        assertThat(responses).hasSize(3);
        assertThat(responses).extracting(QuestionResponse::getQuestion).containsExactly("지원 동기", "관심 분야", "깃허브");
    }

    @Test
    void 빈_목록이면_파트의_문항을_모두_삭제한다() {
        InterviewQuestion old = existingQuestion(11L);
        given(interviewQuestionRepository.findAllByRoundPartOrderByIdAsc(roundPart)).willReturn(List.of(old));

        List<QuestionResponse> responses = service.saveQuestions(2L, new QuestionBulkSaveRequest(List.of()));

        verify(interviewQuestionRepository).deleteAll(List.of(old));
        verify(interviewQuestionRepository, never()).save(any());
        assertThat(responses).isEmpty();
    }

    @Test
    void 문항_하나라도_규칙에_어긋나면_몇_번째인지_알려주고_아무것도_바꾸지_않는다() {
        QuestionSaveRequest invalidChoice = choice("관심 분야", List.of("웹")); // 선택지 2개 미만

        assertThatThrownBy(() -> service.saveQuestions(2L,
                new QuestionBulkSaveRequest(List.of(longText("지원 동기"), invalidChoice))))
                .isInstanceOf(CustomException.class)
                .hasMessageContaining("2번째 문항")
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_QUESTION);

        verify(interviewQuestionRepository, never()).deleteAll(any());
        verify(interviewQuestionRepository, never()).save(any());
    }

    @Test
    void 서류_접수가_시작됐으면_409로_막는다() {
        ReflectionTestUtils.setField(round, "applyPeriod", ApplyPeriod.of(LocalDateTime.now().minusDays(1), null));

        assertThatThrownBy(() -> service.saveQuestions(2L, new QuestionBulkSaveRequest(List.of(longText("지원 동기")))))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_QUESTION_LOCKED);

        verify(interviewQuestionRepository, never()).deleteAll(any());
    }

    @Test
    void 지원서가_접수된_파트면_409로_막는다() {
        given(applicationRepository.existsByRoundPart(roundPart)).willReturn(true);

        assertThatThrownBy(() -> service.saveQuestions(2L, new QuestionBulkSaveRequest(List.of(longText("지원 동기")))))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_QUESTION_LOCKED);

        verify(interviewQuestionRepository, never()).deleteAll(any());
    }

    private InterviewQuestion existingQuestion(Long id) {
        InterviewQuestion question = InterviewQuestion.builder()
                .round(round).roundPart(roundPart).type(QuestionType.LONG_TEXT).required(true).sequence(id.intValue())
                .build();
        ReflectionTestUtils.setField(question, "id", id);
        return question;
    }

    private QuestionSaveRequest longText(String question) {
        return new QuestionSaveRequest(QuestionType.LONG_TEXT, question, null, true, 500, null);
    }

    private QuestionSaveRequest link(String question) {
        return new QuestionSaveRequest(QuestionType.LINK, question, null, false, null, null);
    }

    private QuestionSaveRequest choice(String question, List<String> options) {
        return new QuestionSaveRequest(QuestionType.SINGLE_CHOICE, question, null, true, null, options);
    }
}
