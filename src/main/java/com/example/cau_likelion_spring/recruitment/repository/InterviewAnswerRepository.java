package com.example.cau_likelion_spring.recruitment.repository;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface InterviewAnswerRepository extends JpaRepository<InterviewAnswer, Long> {

    /** 지원서의 2단계 답변 전체 */
    List<InterviewAnswer> findAllByApplication(Application application);

    /** 지원자의 2단계 답변 전체 삭제 (지원자 FK 또는 지원자의 지원서 FK로 걸린 행 모두, 지원자 삭제 시) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from InterviewAnswer ia where ia.applicant = :applicant "
            + "or ia.application in (select a from Application a where a.applicant = :applicant)")
    void deleteAllByApplicant(@Param("applicant") Applicant applicant);
}
