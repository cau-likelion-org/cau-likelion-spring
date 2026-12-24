package com.example.cau_likelion_spring.blog.repository;

import com.example.cau_likelion_spring.blog.domain.Blog;
import com.example.cau_likelion_spring.blog.domain.BlogCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BlogRepository extends JpaRepository<Blog, Long> {

    /** 기수/카테고리/검색어(제목 또는 작성자 포함, 대소문자 무시)로 글을 찾는다. 각 파라미터가 null이면 그 조건은 무시된다. 정렬은 pageable로 받는다. */
    @Query("SELECT b FROM Blog b "
            + "WHERE (:generationId IS NULL OR b.generation.id = :generationId) "
            + "AND (:category IS NULL OR b.category = :category) "
            + "AND (:keyword IS NULL "
            + "     OR LOWER(b.title) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "     OR LOWER(b.writer) LIKE LOWER(CONCAT('%', :keyword, '%')))")
    Page<Blog> search(@Param("generationId") Long generationId, @Param("category") BlogCategory category,
                      @Param("keyword") String keyword, Pageable pageable);
}
