package com.example.cau_likelion_spring.notification.repository;

import com.example.cau_likelion_spring.notification.domain.RecruitmentSubscriber;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface RecruitmentSubscriberRepository extends JpaRepository<RecruitmentSubscriber, Long> {

    Page<RecruitmentSubscriber> findAllByInterestParts_NameOrderByRegisteredAtDesc(String interestPartName, Pageable pageable);

    @Query("SELECT DISTINCT p.name FROM RecruitmentSubscriber s JOIN s.interestParts p ORDER BY p.name")
    List<String> findDistinctInterestPartNames();

    /** 기준 시각 전에 신청한 구독자 일괄 삭제 (관심 파트 매핑은 DB의 ON DELETE CASCADE로 함께 삭제) */
    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM RecruitmentSubscriber s WHERE s.registeredAt < :cutoff")
    int deleteAllRegisteredBefore(@Param("cutoff") LocalDateTime cutoff);
}
