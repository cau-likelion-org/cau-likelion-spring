package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.recruitment.domain.ResultPublishStatus;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.RoundNoticeRequest;
import com.example.cau_likelion_spring.recruitment.dto.RoundNoticeResponse;
import com.example.cau_likelion_spring.recruitment.repository.RoundFaqRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyLong;

@ExtendWith(MockitoExtension.class)
class RoundNoticeServiceTest {

    private static final LocalDateTime START = LocalDateTime.of(2027, 3, 2, 10, 0);
    private static final LocalDateTime DEADLINE = LocalDateTime.of(2027, 3, 9, 23, 59);
    private static final LocalDateTime DOCUMENT_RESULT = LocalDateTime.of(2027, 3, 12, 18, 0);
    private static final LocalDateTime INTERVIEW_START = LocalDateTime.of(2027, 3, 14, 10, 0);
    private static final LocalDateTime INTERVIEW_END = LocalDateTime.of(2027, 3, 16, 18, 0);
    private static final LocalDateTime FINAL_RESULT = LocalDateTime.of(2027, 3, 18, 18, 0);
    private static final LocalDateTime OT = LocalDateTime.of(2027, 3, 20, 14, 0);

    @Mock
    private RoundRepository roundRepository;

    @Mock
    private RoundFaqRepository roundFaqRepository;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @InjectMocks
    private RoundNoticeService service;

    @Test
    void 최종_결과발표_예정일을_공고에_저장하고_결과_공개는_예약_전_그대로다() {
        Round round = Round.builder().build();
        ReflectionTestUtils.setField(round, "id", 1L);
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.saveAll(anyList())).willAnswer(invocation -> invocation.getArgument(0));

        RoundNoticeResponse response = service.createNotice(request(INTERVIEW_END, FINAL_RESULT, OT));

        assertThat(response.finalResultAt()).isEqualTo(FINAL_RESULT);
        assertThat(round.getNoticeSchedule().getFinalResultAt()).isEqualTo(FINAL_RESULT);
        // 공고 안내용 날짜라 공개 예약 시각(finalResultDate)은 비어 있고, 면접 결과 입력도 잠기지 않는다
        assertThat(round.getResultPublication().getFinalPublishAt()).isNull();
        assertThat(round.getFinalPublishStatus(LocalDateTime.now())).isEqualTo(ResultPublishStatus.INPUTTING);
        assertThat(round.isFinalResultLocked(LocalDateTime.now())).isFalse();
    }

    @Test
    void 응답에_회차에_연결된_기수_번호를_내려준다() {
        Round round = roundWithGeneration(15);
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round)).willReturn(List.of());

        assertThat(service.getCurrentNotice().generation()).isEqualTo(15);
    }

    @Test
    void 현재_공고_응답에_결과_확인_종료일을_내려준다() {
        LocalDateTime resultCheckDeadLine = LocalDateTime.of(2027, 3, 25, 23, 59);
        Round round = Round.builder().build();
        round.reserveFinalResult(FINAL_RESULT, resultCheckDeadLine);
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round)).willReturn(List.of());

        assertThat(service.getCurrentNotice().resultCheckEndAt()).isEqualTo(resultCheckDeadLine);
    }

    @Test
    void 최종_결과_예약_전이면_결과_확인_종료일은_null이다() {
        Round round = Round.builder().build();
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round)).willReturn(List.of());

        assertThat(service.getCurrentNotice().resultCheckEndAt()).isNull();
    }

    @Test
    void 최근_공고_응답에_서류와_최종_결과의_실제_공개_일시를_내려준다() {
        LocalDateTime documentPublishAt = DOCUMENT_RESULT.plusHours(1);
        LocalDateTime finalPublishAt = FINAL_RESULT.plusDays(1);
        Round round = Round.builder().applyStartAt(START).applyEndAt(DEADLINE).build();
        ReflectionTestUtils.setField(round, "id", 1L);
        round.updateNoticeSchedule(START, DEADLINE, DOCUMENT_RESULT, INTERVIEW_START, INTERVIEW_END, FINAL_RESULT, OT);
        round.reserveDocumentResult(documentPublishAt);
        round.reserveFinalResult(finalPublishAt, finalPublishAt.plusDays(3));
        given(roundRepository.findTopByApplyPeriod_StartAtIsNotNullOrderByIdDesc()).willReturn(Optional.of(round));
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round)).willReturn(List.of());

        RoundNoticeResponse response = service.getLatestNotice();

        assertThat(response.documentResultPublishAt()).isEqualTo(documentPublishAt);
        assertThat(response.finalResultPublishAt()).isEqualTo(finalPublishAt);
        // 공고 안내용 날짜는 그대로
        assertThat(response.documentResultAt()).isEqualTo(DOCUMENT_RESULT);
        assertThat(response.finalResultAt()).isEqualTo(FINAL_RESULT);
    }

    @Test
    void 결과_공개_예약_전이면_실제_공개_일시는_null이다() {
        Round round = Round.builder().applyStartAt(START).applyEndAt(DEADLINE).build();
        ReflectionTestUtils.setField(round, "id", 1L);
        given(roundRepository.findTopByApplyPeriod_StartAtIsNotNullOrderByIdDesc()).willReturn(Optional.of(round));
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round)).willReturn(List.of());

        RoundNoticeResponse response = service.getLatestNotice();

        assertThat(response.documentResultPublishAt()).isNull();
        assertThat(response.finalResultPublishAt()).isNull();
    }

    @Test
    void 기수가_연결되지_않은_회차면_기수는_null이다() {
        Round round = Round.builder().build();
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round)).willReturn(List.of());

        assertThat(service.getCurrentNotice().generation()).isNull();
    }

    @Test
    void 수정은_FAQ_삭제로_컨텍스트가_비워져도_기수를_쓸_수_있게_기수와_함께_조회한다() {
        Round round = roundWithGeneration(15);
        given(roundRepository.findWithGenerationById(1L)).willReturn(Optional.of(round));
        given(roundFaqRepository.saveAll(anyList())).willAnswer(invocation -> invocation.getArgument(0));
        given(currentRoundFinder.find()).willReturn(round);

        RoundNoticeResponse response = service.updateNotice(1L, request(INTERVIEW_END, FINAL_RESULT, OT));

        assertThat(response.generation()).isEqualTo(15);
        verify(roundRepository, never()).findById(anyLong());
    }

    @Test
    void 최종_결과발표가_면접_종료보다_빠르거나_같으면_400() {
        assertThatThrownBy(() -> service.createNotice(request(INTERVIEW_END, INTERVIEW_END, OT)))
                .isInstanceOf(CustomException.class)
                .hasMessageContaining("최종 결과발표 일시는 면접 종료 일시 이후")
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_ROUND_SCHEDULE);
    }

    @Test
    void OT가_최종_결과발표보다_빠르거나_같으면_400() {
        assertThatThrownBy(() -> service.createNotice(request(INTERVIEW_END, FINAL_RESULT, FINAL_RESULT)))
                .isInstanceOf(CustomException.class)
                .hasMessageContaining("OT 일시는 최종 결과발표 일시 이후")
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_ROUND_SCHEDULE);
    }

    @Test
    void 노출을_끈_항목은_날짜_없이_저장되고_노출_여부가_응답에_나온다() {
        Round round = Round.builder().build();
        given(currentRoundFinder.find()).willReturn(round);
        given(roundFaqRepository.saveAll(anyList())).willAnswer(invocation -> invocation.getArgument(0));

        // 서류 결과발표만 노출, 면접·최종 결과발표·OT는 끄고 날짜 없음
        RoundNoticeResponse response = service.createNotice(new RoundNoticeRequest(
                START, DEADLINE, true, DOCUMENT_RESULT, false, null, null, false, null, false, null, faqs()));

        assertThat(response.documentResultVisible()).isTrue();
        assertThat(response.interviewVisible()).isFalse();
        assertThat(response.finalResultVisible()).isFalse();
        assertThat(response.otVisible()).isFalse();
        assertThat(response.interviewStartAt()).isNull();
        assertThat(response.otAt()).isNull();
        assertThat(round.isNoticeRegistered()).isTrue();
    }

    @Test
    void 노출을_켰는데_날짜가_없으면_400() {
        assertThatThrownBy(() -> service.createNotice(new RoundNoticeRequest(
                START, DEADLINE, true, DOCUMENT_RESULT, true, INTERVIEW_START, null, false, null, false, null, faqs())))
                .isInstanceOf(CustomException.class)
                .hasMessageContaining("면접 종료 일정을 노출하려면 면접 종료 일시를 입력해야 합니다.")
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_ROUND_SCHEDULE);
    }

    @Test
    void 노출을_끈_항목도_날짜를_넣었다면_순서를_검사한다() {
        // OT는 꺼져 있지만 날짜가 서류 결과발표보다 앞서 있음 (중간 항목들은 비어 있어 서류 결과발표 다음으로 비교)
        assertThatThrownBy(() -> service.createNotice(new RoundNoticeRequest(
                START, DEADLINE, true, DOCUMENT_RESULT, false, null, null, false, null, false, DEADLINE.plusHours(1), faqs())))
                .isInstanceOf(CustomException.class)
                .hasMessageContaining("OT 일시는 서류 결과발표 일시 이후여야 합니다.");
    }

    private Round roundWithGeneration(int number) {
        Generation generation = Generation.builder().number(number).year(2027).status(GenerationStatus.BEFORE_ACTIVITY).build();
        Round round = Round.builder().generation(generation).build();
        ReflectionTestUtils.setField(round, "id", 1L);
        return round;
    }

    /** 모든 항목 노출 */
    private RoundNoticeRequest request(LocalDateTime interviewEnd, LocalDateTime finalResult, LocalDateTime ot) {
        return new RoundNoticeRequest(START, DEADLINE, true, DOCUMENT_RESULT, true, INTERVIEW_START, interviewEnd,
                true, finalResult, true, ot, faqs());
    }

    private List<RoundNoticeRequest.FaqItem> faqs() {
        return List.of(new RoundNoticeRequest.FaqItem("비전공자도 지원할 수 있나요?", "네."));
    }
}
