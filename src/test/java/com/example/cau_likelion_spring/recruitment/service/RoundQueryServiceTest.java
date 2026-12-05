package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.RoundSummaryResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class RoundQueryServiceTest {

    @Mock
    private RoundRepository roundRepository;

    @Mock
    private ApplicantRepository applicantRepository;

    @InjectMocks
    private RoundQueryService service;

    @Test
    void 파기된_회차도_목록에_남기고_지원자_데이터_보관_여부를_함께_알려준다() {
        // 15기: 아직 지원자 없음 / 14기: 합격자 보관 중 / 13기: 모두 파기
        Round round15 = round(3L);
        Round round14 = round(2L);
        Round round13 = round(1L);
        given(roundRepository.findAllByOrderByIdDesc()).willReturn(List.of(round15, round14, round13));
        given(applicantRepository.findRoundIdsWithApplicants()).willReturn(Set.of(2L));

        List<RoundSummaryResponse> rounds = service.getRounds();

        assertThat(rounds).extracting(RoundSummaryResponse::id).containsExactly(3L, 2L, 1L);
        assertThat(rounds).extracting(RoundSummaryResponse::hasApplicantData).containsExactly(false, true, false);
    }

    private Round round(Long id) {
        Round round = Round.builder().build();
        ReflectionTestUtils.setField(round, "id", id);
        return round;
    }
}
