package com.example.cau_likelion_spring.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * 신청자에게 모집 공고 이메일을 발송(예정/완료)한 이력
 * 생성 시점에는 PENDING 상태이며 sentAt은 null, 실제 발송 시도 후 markSent()로 상태와 발송 시각이 채워짐
 * 구독자가 삭제(최종 결과 발표일이 지나면 매일 04:00에 그 이전 신청자 초기화 등)되어도 발송 이력 자체는 남아야 하므로 subscriber는 nullable
 * recipientEmail은 생성 시점의 이메일을 스냅샷으로 남겨둔 것이라, 구독자가 나중에 삭제돼도 계속 남아있음
 */
@Entity
@Getter
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailSentLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscriber_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private RecruitmentSubscriber subscriber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "text_id", nullable = false)
    private RecruitmentText recruitmentText;

    @Column(nullable = false)
    private String recipientEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20)")
    private EmailSentStatus status;

    /** 로그 생성 시각 (최초 발송 대상 등록 시각, 재전송이면 재전송 시도한 시각) */
    @CreatedDate
    private LocalDateTime createdAt;

    private LocalDateTime sentAt;

    @Builder
    public EmailSentLog(RecruitmentSubscriber subscriber, RecruitmentText recruitmentText) {
        this.subscriber = subscriber;
        this.recruitmentText = recruitmentText;
        this.recipientEmail = subscriber.getEmail();
        this.status = EmailSentStatus.PENDING;
    }

    public void markSent(EmailSentStatus status) {
        this.status = status;
        this.sentAt = LocalDateTime.now();
    }
}
