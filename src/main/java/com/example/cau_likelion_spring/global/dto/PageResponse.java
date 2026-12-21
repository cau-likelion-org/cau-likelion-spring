package com.example.cau_likelion_spring.global.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * 목록 API의 공통 페이지 응답.
 * Spring의 Page를 그대로 직렬화하면 JSON 모양이 라이브러리 내부 구조를 따라가므로, 필요한 값만 담아 응답한다.
 * page는 화면의 페이지 번호와 맞춰 1부터 시작한다.
 */
public record PageResponse<T>(

        @Schema(description = "현재 페이지의 항목")
        List<T> content,

        @Schema(description = "현재 페이지 번호 (1부터 시작)", example = "1")
        int page,

        @Schema(description = "한 페이지 항목 수", example = "20")
        int size,

        @Schema(description = "전체 항목 수", example = "45")
        long totalElements,

        @Schema(description = "전체 페이지 수", example = "3")
        int totalPages,

        @Schema(description = "다음 페이지가 있는지 여부", example = "true")
        boolean hasNext
) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber() + 1, page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.hasNext());
    }

    public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> mapper) {
        return from(page.map(mapper));
    }

    /** 메모리에서 필터·정렬을 마친 전체 목록에서 요청한 페이지만 잘라 응답한다 */
    public static <T> PageResponse<T> of(List<T> all, Pageable pageable) {
        int from = (int) Math.min(pageable.getOffset(), all.size());
        int to = Math.min(from + pageable.getPageSize(), all.size());
        return from(new PageImpl<>(all.subList(from, to), pageable, all.size()));
    }
}
