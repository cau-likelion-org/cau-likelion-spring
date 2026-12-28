package com.example.cau_likelion_spring.gallery.history.repository;

import com.example.cau_likelion_spring.gallery.history.domain.History;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HistoryRepository extends JpaRepository<History, Long> {

    // 1. 기수 내림차순 -> 2. 시작일 내림차순 -> 3. 이름(title) 오름차순
    Page<History> findAllByOrderByGeneration_NumberDescStartDateDescTitleAsc(Pageable pageable);

    // 기수로 필터링된 조회: 기수는 이미 고정이라 정렬에서 제외, 시작일 내림차순 -> 이름 오름차순
    Page<History> findByGeneration_NumberOrderByStartDateDescTitleAsc(Integer generationNumber, Pageable pageable);
}
