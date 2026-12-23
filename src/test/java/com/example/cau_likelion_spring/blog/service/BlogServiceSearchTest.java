package com.example.cau_likelion_spring.blog.service;

import com.example.cau_likelion_spring.blog.domain.Blog;
import com.example.cau_likelion_spring.blog.domain.BlogCategory;
import com.example.cau_likelion_spring.blog.dto.BlogResponse;
import com.example.cau_likelion_spring.blog.repository.BlogRepository;
import com.example.cau_likelion_spring.global.config.JpaAuditingConfig;
import com.example.cau_likelion_spring.global.dto.PageResponse;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 블로그 목록의 검색어·필터 쿼리와, 작성일 없는 글을 맨 뒤로 보내는 정렬이 실제 쿼리에서 함께 동작하는지 확인 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BlogService.class, JpaAuditingConfig.class})
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        // Generation.year가 H2 표준 모드에선 예약어라서 테스트 DB에서만 YEAR를 비예약어로 취급
        "spring.datasource.url=jdbc:h2:mem:blog-search-test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=YEAR",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
})
class BlogServiceSearchTest {

    @Autowired
    private BlogService blogService;

    @Autowired
    private BlogRepository blogRepository;

    @Autowired
    private GenerationRepository generationRepository;

    @MockitoBean
    private BlogScrapingService blogScrapingService;

    private Generation generation13;

    @BeforeEach
    void setUp() {
        generation13 = generationRepository.save(
                Generation.builder().number(13).year(2025).status(GenerationStatus.AFTER_ACTIVITY).build());
        Generation generation14 = generationRepository.save(
                Generation.builder().number(14).year(2026).status(GenerationStatus.IN_ACTIVITY).build());

        save(generation13, "Spring 회고", "김멋사", BlogCategory.PROJECT_REVIEW, LocalDate.of(2026, 1, 10));
        save(generation13, "해커톤 후기", "이사자", BlogCategory.ACTIVITY_REVIEW, null);
        save(generation14, "인턴 후기", "spring러버", BlogCategory.CAREER, LocalDate.of(2026, 5, 1));
        save(generation14, "작성일 없는 글", "박사자", BlogCategory.ETC, null);
    }

    @Test
    void 검색어는_제목이나_작성자에_대소문자_구분_없이_포함되면_찾고_작성일_최신순_작성일_없는_글은_뒤로_보낸다() {
        PageResponse<BlogResponse> response = blogService.getAll(null, null, " SPRING ", PageRequest.of(0, 20));

        assertThat(response.content()).extracting(BlogResponse::title).containsExactly("인턴 후기", "Spring 회고");
        assertThat(response.totalElements()).isEqualTo(2);
    }

    @Test
    void 검색어가_없으면_전체를_작성일_최신순으로_보여주고_작성일_없는_글은_제목순으로_맨_뒤에_둔다() {
        PageResponse<BlogResponse> response = blogService.getAll(null, null, "  ", PageRequest.of(0, 20));

        assertThat(response.content()).extracting(BlogResponse::title)
                .containsExactly("인턴 후기", "Spring 회고", "작성일 없는 글", "해커톤 후기");
    }

    @Test
    void 기수_카테고리_검색어는_모두_맞아야_통과하고_전체_개수도_조건_기준으로_센다() {
        PageResponse<BlogResponse> byGeneration = blogService.getAll(generation13.getId(), null, null, PageRequest.of(0, 1));
        PageResponse<BlogResponse> allConditions = blogService.getAll(
                generation13.getId(), BlogCategory.ACTIVITY_REVIEW, "사자", PageRequest.of(0, 20));

        assertThat(byGeneration.totalElements()).isEqualTo(2);
        assertThat(byGeneration.content()).extracting(BlogResponse::title).containsExactly("Spring 회고");
        assertThat(allConditions.content()).extracting(BlogResponse::title).containsExactly("해커톤 후기");
    }

    private void save(Generation generation, String title, String writer, BlogCategory category, LocalDate publishedDate) {
        blogRepository.save(Blog.builder()
                .generation(generation).title(title).writer(writer).category(category)
                .url("https://blog.example.com/" + title).publishedDate(publishedDate)
                .build());
    }
}
