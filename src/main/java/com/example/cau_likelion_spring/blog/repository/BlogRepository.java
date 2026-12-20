package com.example.cau_likelion_spring.blog.repository;

import com.example.cau_likelion_spring.blog.domain.Blog;
import com.example.cau_likelion_spring.blog.domain.BlogCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BlogRepository extends JpaRepository<Blog, Long> {

    Page<Blog> findByGeneration_IdAndCategory(Long generationId, BlogCategory category, Pageable pageable);

    Page<Blog> findByGeneration_Id(Long generationId, Pageable pageable);

    Page<Blog> findByCategory(BlogCategory category, Pageable pageable);
}
