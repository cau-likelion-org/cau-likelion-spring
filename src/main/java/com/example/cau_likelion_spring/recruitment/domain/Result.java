package com.example.cau_likelion_spring.recruitment.domain;

import com.example.cau_likelion_spring.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 지원 결과.
 * "result"는 의미가 너무 일반적이고 일부 DB에서 키워드로 쓰여 헷갈릴 수 있어,
 * recruitment_ 접두어를 붙인 테이블명을 명시한다.
 * 결과 미입력은 null이다.
 */
@Entity
@Table(name = "recruitment_result")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Result extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id")
    private Application application;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "applicant_id")
    private Applicant applicant;

    /** 서류 결과 */
    @Enumerated(EnumType.STRING)
    private ApplicationResult documentResult;

    /** 면접(최종) 결과 */
    @Enumerated(EnumType.STRING)
    private ApplicationResult finalResult;

    private LocalDateTime fixedInterviewDate;

    private String fixedInterviewSpot;

    @Builder
    public Result(Application application, Applicant applicant, ApplicationResult documentResult,
                  ApplicationResult finalResult, LocalDateTime fixedInterviewDate,
                  String fixedInterviewSpot) {
        this.application = application;
        this.applicant = applicant;
        this.documentResult = documentResult;
        this.finalResult = finalResult;
        this.fixedInterviewDate = fixedInterviewDate;
        this.fixedInterviewSpot = fixedInterviewSpot;
    }

    /**
     * 서류 결과 변경 (이력 미보관, 덮어쓰기).
     * 합격이 아니게 되면 서류 합격자에게만 있는 면접 결과·확정 면접 일정을 함께 비운다.
     * 남겨 두면 다시 합격으로 바꿨을 때 예전 일정이 담긴 합격 안내가 바로 보이고,
     * 최종 합격·탈락 필터와 대시보드 집계, 파기 대상 분류(최종 합격자는 더 오래 보관)에 서류 불합격자가 섞인다.
     */
    public void changeDocumentResult(ApplicationResult documentResult) {
        this.documentResult = documentResult;
        if (documentResult != ApplicationResult.PASS) {
            this.finalResult = null;
            this.fixedInterviewDate = null;
            this.fixedInterviewSpot = null;
        }
    }

    /** 면접(최종) 결과 변경 (이력 미보관, 덮어쓰기) */
    public void changeFinalResult(ApplicationResult finalResult) {
        this.finalResult = finalResult;
    }

    /** 확정 면접 일시·장소 입력 (덮어쓰기) */
    public void changeInterviewSchedule(LocalDateTime fixedInterviewDate, String fixedInterviewSpot) {
        this.fixedInterviewDate = fixedInterviewDate;
        this.fixedInterviewSpot = fixedInterviewSpot;
    }

    public boolean isDocumentPassed() {
        return documentResult == ApplicationResult.PASS;
    }

    /** 확정 면접 일시·장소가 모두 입력됐는지 (결과 공개 조건·notEnteredCount와 같은 기준) */
    public boolean isInterviewScheduleEntered() {
        return fixedInterviewDate != null && StringUtils.hasText(fixedInterviewSpot);
    }
}
