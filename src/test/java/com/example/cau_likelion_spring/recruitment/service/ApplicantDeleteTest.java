package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** ApplicantAdminService 지원자 삭제 (실제 삭제는 ApplicantDataEraser, ApplicantDataEraserTest 참고) */
@ExtendWith(MockitoExtension.class)
class ApplicantDeleteTest {

    @Mock
    private ApplicantRepository applicantRepository;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @Mock
    private ApplicantDataEraser applicantDataEraser;

    @Mock
    private StatsSnapshotService statsSnapshotService;

    @InjectMocks
    private ApplicantAdminService service;

    @Test
    void 진행_중인_회차면_스냅샷_없이_지원자를_지운다() {
        Round round = round(null);
        Applicant applicant = applicant(round);
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));

        service.deleteApplicant(7L);

        verify(applicantDataEraser).erase(List.of(applicant));
        verifyNoInteractions(statsSnapshotService);
    }

    @Test
    void 끝난_회차면_지우기_전에_통계_스냅샷을_먼저_만든다() {
        Round round = round(LocalDateTime.now().minusDays(1));
        Applicant applicant = applicant(round);
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));

        service.deleteApplicant(7L);

        InOrder order = inOrder(statsSnapshotService, applicantDataEraser);
        order.verify(statsSnapshotService).createSnapshotIfAbsent(round);
        order.verify(applicantDataEraser).erase(List.of(applicant));
    }

    @Test
    void 다른_회차_지원자면_404이고_아무것도_지우지_않는다() {
        Round round = round(null);
        Round otherRound = Round.builder().build();
        ReflectionTestUtils.setField(otherRound, "id", 2L);
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findById(8L)).willReturn(Optional.of(Applicant.builder().round(otherRound).build()));

        assertThatThrownBy(() -> service.deleteApplicant(8L))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND);
        verify(applicantDataEraser, never()).erase(any());
    }

    private Round round(LocalDateTime resultCheckDeadLine) {
        Round round = Round.builder().resultCheckDeadLine(resultCheckDeadLine).build();
        ReflectionTestUtils.setField(round, "id", 1L);
        return round;
    }

    private Applicant applicant(Round round) {
        Applicant applicant = Applicant.builder().round(round).name("홍길동").email("a@cau.ac.kr").build();
        ReflectionTestUtils.setField(applicant, "id", 7L);
        return applicant;
    }
}
