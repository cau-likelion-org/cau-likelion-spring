package com.example.cau_likelion_spring.recruitment.repository;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.InterviewAnswer;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

import java.util.List;

public interface InterviewAnswerRepository extends JpaRepository<InterviewAnswer, Long> {

    /** 지원서의 2단계 답변 전체 */
    List<InterviewAnswer> findAllByApplication(Application application);

    /** 여러 지원서의 2단계 답변 (CSV 다운로드용, 지원서마다 따로 조회하지 않게) */
    List<InterviewAnswer> findAllByApplicationIn(Collection<Application> applications);

    /** 지원서들의 파일 문항 답변 (업로드 파일 S3 키, 지원자 삭제·파기 때 S3 파일을 지우기 위해) */
    @Query("select ia.answer from InterviewAnswer ia "
            + "where ia.application in :applications and ia.interviewQuestion.type = :type")
    List<String> findAnswersByApplicationInAndQuestionType(@Param("applications") Collection<Application> applications,
                                                          @Param("type") QuestionType type);

    /** 지원자들의 2단계 답변 전체 삭제 (지원자 FK 또는 지원자의 지원서 FK로 걸린 행 모두, 지원자 삭제·파기 시) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from InterviewAnswer ia where ia.applicant in :applicants "
            + "or ia.application in (select a from Application a where a.applicant in :applicants)")
    void deleteAllByApplicantIn(@Param("applicants") Collection<Applicant> applicants);
}
