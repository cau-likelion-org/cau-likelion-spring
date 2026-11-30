package com.example.cau_likelion_spring.recruitment.repository;

import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface InterviewTimeRepository extends JpaRepository<InterviewTime, Long> {

    /** 해당 회차의 면접 가능 시간을 일시 오름차순으로 */
    List<InterviewTime> findAllByRoundOrderByInterviewDateAsc(Round round);

    /** 회차의 면접 가능 시간 전체 삭제 (설정 재저장 시, 한 번의 DELETE 쿼리) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from InterviewTime t where t.round = :round")
    void deleteAllByRound(Round round);
}
