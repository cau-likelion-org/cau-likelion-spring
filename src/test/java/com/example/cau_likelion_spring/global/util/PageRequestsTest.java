package com.example.cau_likelion_spring.global.util;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageRequestsTest {

    @Test
    void 화면의_페이지_번호는_1부터_받아_0부터_시작하는_번호로_바꾼다() {
        PageRequest pageRequest = PageRequests.of(3, 20);

        assertThat(pageRequest.getPageNumber()).isEqualTo(2);
        assertThat(pageRequest.getPageSize()).isEqualTo(20);
        assertThat(pageRequest.getOffset()).isEqualTo(40);
    }

    @Test
    void size는_상한까지_허용한다() {
        assertThat(PageRequests.of(1, PageRequests.MAX_SIZE).getPageSize()).isEqualTo(PageRequests.MAX_SIZE);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void page가_1보다_작으면_예외(int page) {
        assertThatThrownBy(() -> PageRequests.of(page, 20))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, PageRequests.MAX_SIZE + 1})
    void size가_범위를_벗어나면_예외(int size) {
        assertThatThrownBy(() -> PageRequests.of(1, size))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
