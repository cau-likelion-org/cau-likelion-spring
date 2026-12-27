package com.example.cau_likelion_spring.recruitment.dto;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InterviewInfoPageResponseTest {

    private static final LocalDateTime SCHEDULED = LocalDateTime.of(2027, 3, 14, 10, 30);

    @Test
    void 미입력_인원은_현재_페이지가_아니라_전체_기준으로_세고_일시나_장소가_비면_미입력이다() {
        List<InterviewInfoResponse> all = List.of(
                info(1L, SCHEDULED, "310관 728호"),
                info(2L, null, null),            // 미입력
                info(3L, SCHEDULED, null),       // 장소가 없으면 미입력 (결과 공개 조건과 같은 기준)
                info(4L, null, "310관 728호"),   // 일시가 없으면 미입력
                info(5L, null, null));           // 미입력

        InterviewInfoPageResponse response = InterviewInfoPageResponse.of(all, PageRequest.of(0, 2));

        assertThat(response.content()).extracting(InterviewInfoResponse::applicationId).containsExactly(1L, 2L);
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.hasNext()).isTrue();
        assertThat(response.notEnteredCount()).isEqualTo(4);
    }

    @Test
    void 서류_합격자가_없으면_빈_목록에_미입력_0명이다() {
        InterviewInfoPageResponse response = InterviewInfoPageResponse.of(List.of(), PageRequest.of(0, 4));

        assertThat(response.content()).isEmpty();
        assertThat(response.totalElements()).isZero();
        assertThat(response.notEnteredCount()).isZero();
    }

    private static InterviewInfoResponse info(Long applicationId, LocalDateTime date, String spot) {
        return new InterviewInfoResponse(applicationId, "지원자" + applicationId, "백엔드", List.of(), date, spot);
    }
}
