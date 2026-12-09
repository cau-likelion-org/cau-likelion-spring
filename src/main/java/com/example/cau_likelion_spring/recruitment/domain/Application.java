package com.example.cau_likelion_spring.recruitment.domain;

import com.example.cau_likelion_spring.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 지원서.
 * "application"은 의미가 너무 일반적이고(스프링 Application 클래스 등과 헷갈림)
 * 다른 도메인 테이블과 겹칠 수 있어, recruitment_ 접두어를 붙인 테이블명을 명시한다.
 * 회차는 roundPart.round로 찾는다.
 */
@Entity
@Table(name = "recruitment_application")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Application extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "applicant_id")
    private Applicant applicant;

    /** 지원 파트 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "round_part_id")
    private RoundPart roundPart;

    @Column(length = 10)
    private String studentNumber;

    @Column(length = 50)
    private String department;

    @Enumerated(EnumType.STRING)
    private Grade grade;

    private Integer semester;

    @Enumerated(EnumType.STRING)
    private EnrollmentStatus enrollment;

    /**
     * 포탈 내정보수정 캡처의 S3 키 (recruitment/{회차}/{지원자}/{랜덤}.{확장자}).
     * 비공개 경로라 URL이 아닌 키를 저장하고, 볼 때는 RecruitmentFileStorage.createViewUrl로 열람 주소를 만든다.
     */
    private String capInfo;

    /** 포탈 캡처 파일 크기 (바이트, 제출 때 S3에서 확인한 값). 크기 저장 전에 제출된 지원서면 null */
    private Long capInfoSize;

    @Enumerated(EnumType.STRING)
    private ApplicationSource source;

    private LocalDateTime submitAt;

    @Builder
    public Application(Applicant applicant, RoundPart roundPart, String studentNumber, String department,
                       Grade grade, Integer semester, EnrollmentStatus enrollment, String capInfo,
                       Long capInfoSize, ApplicationSource source, LocalDateTime submitAt) {
        this.applicant = applicant;
        this.roundPart = roundPart;
        this.studentNumber = studentNumber;
        this.department = department;
        this.grade = grade;
        this.semester = semester;
        this.enrollment = enrollment;
        this.capInfo = capInfo;
        this.capInfoSize = capInfoSize;
        this.source = source;
        this.submitAt = submitAt;
    }
}
