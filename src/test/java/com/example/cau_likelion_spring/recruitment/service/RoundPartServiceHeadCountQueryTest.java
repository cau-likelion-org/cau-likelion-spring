package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.organization.domain.Part;
import com.example.cau_likelion_spring.organization.repository.PartRepository;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.domain.RoundPart;
import com.example.cau_likelion_spring.recruitment.dto.RoundPartHeadCountResponse;
import com.example.cau_likelion_spring.recruitment.dto.RoundPartHeadCountResponse.PartHeadCountDetail;
import com.example.cau_likelion_spring.recruitment.repository.RoundPartRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

/** 파트·정원 조회가 roundId를 받으면 그 회차, 없으면 현재 회차를 기준으로 하는지 확인 */
@ExtendWith(MockitoExtension.class)
class RoundPartServiceHeadCountQueryTest {

    @Mock
    private PartRepository partRepository;
    @Mock
    private RoundPartRepository roundPartRepository;
    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @InjectMocks
    private RoundPartService service;

    @Test
    void roundId를_주면_그_회차의_파트와_정원을_조회한다() {
        Generation generation = Generation.builder().number(13).year(2025).status(GenerationStatus.AFTER_ACTIVITY).build();
        ReflectionTestUtils.setField(generation, "id", 13L);
        Round pastRound = Round.builder().generation(generation).build();
        ReflectionTestUtils.setField(pastRound, "id", 5L);
        Part backend = Part.builder().generation(generation).name("백엔드").build();
        ReflectionTestUtils.setField(backend, "id", 1L);
        Part design = Part.builder().generation(generation).name("디자인").build();
        ReflectionTestUtils.setField(design, "id", 2L);
        RoundPart backendRoundPart = RoundPart.builder().round(pastRound).part("백엔드").headCount(10).build();
        ReflectionTestUtils.setField(backendRoundPart, "id", 50L);

        given(currentRoundFinder.findOrCurrent(5L)).willReturn(pastRound);
        given(partRepository.findAllByGeneration_Id(13L)).willReturn(List.of(design, backend));
        given(roundPartRepository.findAllByRoundOrderByIdAsc(pastRound)).willReturn(List.of(backendRoundPart));

        RoundPartHeadCountResponse response = service.getHeadCounts(5L);

        assertThat(response.getRoundId()).isEqualTo(5L);
        assertThat(response.getGeneration()).isEqualTo(13);
        assertThat(response.getParts()).extracting(PartHeadCountDetail::getPartName).containsExactly("백엔드", "디자인");
        assertThat(response.getParts()).extracting(PartHeadCountDetail::getHeadCount).containsExactly(10, null);
    }
}
