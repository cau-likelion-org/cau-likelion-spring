package com.example.cau_likelion_spring.global.util;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import org.springframework.data.domain.PageRequest;

/**
 * 목록 API의 page·size 요청값을 검증해 PageRequest로 바꾼다.
 * page는 화면의 페이지 번호와 맞춰 1부터 받고, Spring Data에는 0부터 넘긴다.
 * size는 한 번에 전체를 가져가는 요청을 막기 위해 상한을 둔다.
 */
public final class PageRequests {

    public static final int MAX_SIZE = 100;

    private PageRequests() {
    }

    public static PageRequest of(int page, int size) {
        if (page < 1) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "page는 1 이상이어야 합니다.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "size는 1 이상 " + MAX_SIZE + " 이하여야 합니다.");
        }
        return PageRequest.of(page - 1, size);
    }
}
