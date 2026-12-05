package com.example.cau_likelion_spring.recruitment.repository;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicantInterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ApplicantInterviewTimeRepository extends JpaRepository<ApplicantInterviewTime, Long> {

    /** 지원자가 해당 회차에서 고른 면접 가능 시간 (면접 시간을 함께 조회) */
    @EntityGraph(attributePaths = "interviewTime")
    List<ApplicantInterviewTime> findAllByApplicantAndInterviewTime_Round(Applicant applicant, Round round);

    /** 해당 회차의 면접 가능 시간을 고른 지원자가 있는지 */
    boolean existsByInterviewTime_Round(Round round);

    /** 회차 지원자 전체가 고른 면접 가능 시간 (CSV 다운로드용, 시간 칸을 함께 불러와 N+1 방지) */
    @EntityGraph(attributePaths = "interviewTime")
    List<ApplicantInterviewTime> findAllByInterviewTime_Round(Round round);

    /** 지원자들이 고른 면접 가능 시간 전체 삭제 (지원자 삭제·파기 시) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from ApplicantInterviewTime t where t.applicant in :applicants")
    void deleteAllByApplicantIn(@Param("applicants") Collection<Applicant> applicants);
}
