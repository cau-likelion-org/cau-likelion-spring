package com.example.cau_likelion_spring.global.dto;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class PageResponseTest {

    private static final List<Integer> SEVEN_ITEMS = IntStream.rangeClosed(1, 7).boxed().toList();

    @Test
    void 메모리_목록에서_요청한_페이지만_자른다() {
        PageResponse<Integer> response = PageResponse.of(SEVEN_ITEMS, PageRequest.of(0, 3));

        assertThat(response.content()).containsExactly(1, 2, 3);
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(3);
        assertThat(response.totalElements()).isEqualTo(7);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.hasNext()).isTrue();
    }

    @Test
    void 마지막_페이지는_남은_항목만_담고_다음_페이지가_없다() {
        PageResponse<Integer> response = PageResponse.of(SEVEN_ITEMS, PageRequest.of(2, 3));

        assertThat(response.content()).containsExactly(7);
        assertThat(response.page()).isEqualTo(3);
        assertThat(response.totalElements()).isEqualTo(7);
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    void 마지막_페이지를_넘으면_빈_목록이고_전체_개수는_유지한다() {
        PageResponse<Integer> response = PageResponse.of(SEVEN_ITEMS, PageRequest.of(5, 3));

        assertThat(response.content()).isEmpty();
        assertThat(response.page()).isEqualTo(6);
        assertThat(response.totalElements()).isEqualTo(7);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    void 빈_목록이면_전체_페이지가_0이다() {
        PageResponse<Integer> response = PageResponse.of(List.of(), PageRequest.of(0, 3));

        assertThat(response.content()).isEmpty();
        assertThat(response.totalElements()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    void DB_페이지를_변환하며_항목을_바꾸고_페이지_번호는_1부터_응답한다() {
        PageImpl<Integer> page = new PageImpl<>(List.of(4, 5, 6), PageRequest.of(1, 3), 7);

        PageResponse<String> response = PageResponse.from(page, String::valueOf);

        assertThat(response.content()).containsExactly("4", "5", "6");
        assertThat(response.page()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(7);
        assertThat(response.hasNext()).isTrue();
    }
}
