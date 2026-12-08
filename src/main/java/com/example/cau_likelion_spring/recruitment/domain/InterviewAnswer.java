package com.example.cau_likelion_spring.recruitment.domain;

import com.example.cau_likelion_spring.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "recruitment_interview_answer")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InterviewAnswer extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interview_question_id")
    private InterviewQuestion interviewQuestion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "round_part_id")
    private RoundPart roundPart;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "round_id")
    private Round round;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id")
    private Application application;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "applicant_id")
    private Applicant applicant;

    @Column(columnDefinition = "TEXT")
    private String answer;

    /** 파일 문항 답변의 파일 크기 (바이트, 제출 때 S3에서 확인한 값). 파일 문항이 아니거나 크기 저장 전 답변이면 null */
    private Long fileSize;

    @Builder
    public InterviewAnswer(InterviewQuestion interviewQuestion, RoundPart roundPart, Round round,
                           Application application, Applicant applicant, String answer, Long fileSize) {
        this.interviewQuestion = interviewQuestion;
        this.roundPart = roundPart;
        this.round = round;
        this.application = application;
        this.applicant = applicant;
        this.answer = answer;
        this.fileSize = fileSize;
    }
}
