package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CurrentRoundFinderTest {

    @Mock
    private RoundRepository roundRepository;

    @InjectMocks
    private CurrentRoundFinder finder;

    @Test
    void roundId가_없으면_현재_회차() {
        Round current = Round.builder().build();
        given(roundRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(current));

        assertThat(finder.findOrCurrent(null)).isSameAs(current);
        verify(roundRepository, never()).findById(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void roundId가_있으면_그_회차() {
        Round past = Round.builder().build();
        given(roundRepository.findById(3L)).willReturn(Optional.of(past));

        assertThat(finder.findOrCurrent(3L)).isSameAs(past);
        verify(roundRepository, never()).findTopByOrderByIdDesc();
    }

    @Test
    void 없는_회차면_404() {
        given(roundRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> finder.findOrCurrent(99L))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_ROUND_NOT_FOUND);
    }
}
