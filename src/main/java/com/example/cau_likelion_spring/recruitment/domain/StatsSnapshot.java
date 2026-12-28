package com.example.cau_likelion_spring.recruitment.domain;

import com.example.cau_likelion_spring.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 회차 통계 스냅샷 (지표 1개 = 1행).
 * 지원 데이터를 파기해도 회차별 통계를 보여주기 위해 개인을 식별할 수 없는 집계만 보관한다.
 * 결과 확인 종료 후 대시보드를 처음 조회할 때나 지원 데이터 파기 직전에 회차당 한 번만 만들고,
 * 이후에는 다시 만들거나 덮어쓰지 않는다 (StatsSnapshotService 참고).
 */
@Entity
@Table(name = "recruitment_stats_snapshot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StatsSnapshot extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "round_id")
    private Round round;

    @Enumerated(EnumType.STRING)
    @Column(length = 50)
    private StatsMetricType metricType;

    /**
     * 파트명. 학과 비율(DEPARTMENT_RATE)을 파트별로 나눌 때만 쓴다.
     * null이면 전체 기준이고, 다른 지표는 항상 null이다.
     */
    @Column(length = 50)
    private String part;

    /** 구분 값 (파트명, 학과, 날짜 등). 전체 합계 지표면 null */
    @Column(length = 100)
    private String dimensionKey;

    /**
     * 지표 값 (인원, 비율). 비율은 아랫값이 0이면 null.
     * "value"는 MySQL 키워드라 컬럼명으로 그대로 쓰면 쿼리가 헷갈리므로 metric_value로 지정한다.
     */
    @Column(name = "metric_value")
    private Double value;

    /** 집계 당시 회차의 서류 접수 마감 시각 (기록용) */
    private LocalDateTime basisApplyEndAt;

    @Builder
    public StatsSnapshot(Round round, StatsMetricType metricType, String part, String dimensionKey,
                         Double value, LocalDateTime basisApplyEndAt) {
        this.round = round;
        this.metricType = metricType;
        this.part = part;
        this.dimensionKey = dimensionKey;
        this.value = value;
        this.basisApplyEndAt = basisApplyEndAt;
    }
}
