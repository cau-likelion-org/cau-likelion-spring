package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import com.example.cau_likelion_spring.recruitment.service.ApplicantDataPurgeService.PurgeResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ApplicantDataPurgeServiceTest {

    /** 최종 결과 공개 일시 (모집 종료일) */
    private static final LocalDateTime FINAL_PUBLISHED_AT = LocalDateTime.of(2027, 3, 20, 18, 0);

    /** 결과 확인 종료일 */
    private static final LocalDateTime CLOSED_AT = LocalDateTime.of(2027, 3, 31, 23, 59);

    @Mock
    private RoundRepository roundRepository;

    @Mock
    private ApplicantRepository applicantRepository;

    @Mock
    private ResultRepository resultRepository;

    @Mock
    private StatsSnapshotService statsSnapshotService;

    @Mock
    private ApplicantDataEraser applicantDataEraser;

    @InjectMocks
    private ApplicantDataPurgeService service;

    private final Applicant passed = applicant(1L);
    private final Applicant failed = applicant(2L);
    private final Applicant notSubmitted = applicant(3L);

    @Test
    void 모집_종료_3개월이_지나면_합격자는_남기고_불합격자와_미제출자를_파기한다() {
        Round round = givenRound(CLOSED_AT, 2027);

        PurgeResult result = service.purgeRound(1L, FINAL_PUBLISHED_AT.plusMonths(3).plusMinutes(1));

        verify(applicantDataEraser).erase(List.of(failed, notSubmitted));
        assertThat(result).isEqualTo(new PurgeResult(0, 2));
    }

    @Test
    void 원본을_지우기_전에_같은_흐름에서_통계_스냅샷을_먼저_만든다() {
        Round round = givenRound(CLOSED_AT, 2027);

        service.purgeRound(1L, FINAL_PUBLISHED_AT.plusMonths(4));

        InOrder order = inOrder(statsSnapshotService, applicantDataEraser);
        order.verify(statsSnapshotService).createSnapshotIfAbsent(round);
        order.verify(applicantDataEraser).erase(any());
    }

    @Test
    void 스냅샷_생성이_실패하면_아무것도_지우지_않는다() {
        Round round = givenRound(CLOSED_AT, 2027);
        given(statsSnapshotService.createSnapshotIfAbsent(round)).willThrow(new IllegalStateException("집계 실패"));

        assertThatThrownBy(() -> service.purgeRound(1L, FINAL_PUBLISHED_AT.plusMonths(4)))
                .isInstanceOf(IllegalStateException.class);
        verify(applicantDataEraser, never()).erase(any());
    }

    @Test
    void 모집_종료_3개월_전이면_아무것도_하지_않는다() {
        givenRoundOnly(CLOSED_AT, 2027);

        PurgeResult result = service.purgeRound(1L, FINAL_PUBLISHED_AT.plusMonths(3));

        assertThat(result).isEqualTo(PurgeResult.NONE);
        verifyNoInteractions(statsSnapshotService, applicantDataEraser);
    }

    @Test
    void 합격자는_활동_연도_12월_31일이_지나야_파기한다() {
        givenRound(CLOSED_AT, 2027);

        // 12월 31일 당일: 합격자는 아직 (불합격·미제출자만)
        service.purgeRound(1L, LocalDateTime.of(2027, 12, 31, 23, 59));
        verify(applicantDataEraser).erase(List.of(failed, notSubmitted));

        // 다음 해 1월 1일: 합격자까지 (불합격·미제출자는 이미 지워졌다고 가정하지 않고 남은 지원자 전체)
        PurgeResult result = service.purgeRound(1L, LocalDateTime.of(2028, 1, 1, 0, 0));
        verify(applicantDataEraser).erase(List.of(passed, failed, notSubmitted));
        assertThat(result).isEqualTo(new PurgeResult(1, 2));
    }

    @Test
    void 기수_연도를_알_수_없으면_합격자는_파기하지_않는다() {
        givenRound(CLOSED_AT, null);

        PurgeResult result = service.purgeRound(1L, LocalDateTime.of(2030, 1, 1, 0, 0));

        verify(applicantDataEraser).erase(List.of(failed, notSubmitted));
        assertThat(result.passedCount()).isZero();
    }

    @Test
    void 최종_결과를_예약하지_않은_회차는_파기하지_않는다() {
        givenRoundOnly(null, 2027);

        assertThat(service.purgeRound(1L, LocalDateTime.of(2030, 1, 1, 0, 0))).isEqualTo(PurgeResult.NONE);
        verifyNoInteractions(statsSnapshotService, applicantDataEraser);
    }

    @Test
    void 파기할_지원자가_없으면_스냅샷도_만들지_않는다() {
        Round round = givenRoundOnly(CLOSED_AT, 2027);
        given(resultRepository.findApplicantIdsByFinalResult(round, ApplicationResult.PASS)).willReturn(List.of());
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of());

        assertThat(service.purgeRound(1L, FINAL_PUBLISHED_AT.plusMonths(4))).isEqualTo(PurgeResult.NONE);
        verifyNoInteractions(statsSnapshotService, applicantDataEraser);
    }

    @Test
    void 공고의_발표_예정일이_아니라_실제_공개_일시로_판정한다() {
        Round round = givenRoundOnly(CLOSED_AT, 2027);
        round.updateNoticeSchedule(null, null, null, null, null, FINAL_PUBLISHED_AT.minusMonths(1), null);

        assertThat(service.purgeRound(1L, FINAL_PUBLISHED_AT.plusMonths(3))).isEqualTo(PurgeResult.NONE);
    }

    @Test
    void 보관_기간이_지나도_결과_확인_기간이_끝나지_않았으면_파기하지_않는다() {
        LocalDateTime lateClosedAt = FINAL_PUBLISHED_AT.plusMonths(5);
        givenRoundOnly(lateClosedAt, 2027);

        assertThat(service.purgeRound(1L, lateClosedAt)).isEqualTo(PurgeResult.NONE);
        verifyNoInteractions(statsSnapshotService, applicantDataEraser);
    }

    /** 합격자 1명(id 1), 불합격자 1명(id 2), 미제출자 1명(id 3)이 있는 회차 */
    private Round givenRound(LocalDateTime resultCheckEndAt, Integer year) {
        Round round = givenRoundOnly(resultCheckEndAt, year);
        given(resultRepository.findApplicantIdsByFinalResult(round, ApplicationResult.PASS)).willReturn(List.of(1L));
        given(applicantRepository.findAllByRoundOrderByIdAsc(round)).willReturn(List.of(passed, failed, notSubmitted));
        return round;
    }

    private Round givenRoundOnly(LocalDateTime resultCheckEndAt, Integer year) {
        Generation generation = Generation.builder().number(14).year(year).status(GenerationStatus.BEFORE_ACTIVITY).build();
        Round round = Round.builder().generation(generation).build();
        if (resultCheckEndAt != null) {
            round.reserveFinalResult(FINAL_PUBLISHED_AT, resultCheckEndAt);
        }
        ReflectionTestUtils.setField(round, "id", 1L);
        given(roundRepository.findById(1L)).willReturn(Optional.of(round));
        return round;
    }

    private static Applicant applicant(Long id) {
        Applicant applicant = Applicant.builder().name("지원자" + id).build();
        ReflectionTestUtils.setField(applicant, "id", id);
        return applicant;
    }
}
