package com.example.cau_likelion_spring.recruitment.scheduler;

import com.example.cau_likelion_spring.recruitment.service.ApplicantDataPurgeService;
import com.example.cau_likelion_spring.recruitment.service.ApplicantDataPurgeService.PurgeResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 보관 기간이 지난 지원자 데이터를 하루 한 번 파기한다 (7.7.5, 기준은 ApplicantDataPurgeService 참고).
 * 회차마다 따로 트랜잭션을 열어, 한 회차가 실패해도 나머지 회차는 계속 파기하고 실패한 회차는 다음 실행 때 다시 시도한다.
 * 로그에는 회차 id와 인원만 남긴다 (개인 정보 없음).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApplicantDataPurgeScheduler {

    private final ApplicantDataPurgeService applicantDataPurgeService;

    @Scheduled(cron = "${recruitment.data-retention.purge-cron}")
    public void purgeExpired() {
        LocalDateTime now = LocalDateTime.now();
        int total = 0;
        for (Long roundId : applicantDataPurgeService.findCandidateRoundIds()) {
            try {
                PurgeResult result = applicantDataPurgeService.purgeRound(roundId, now);
                if (result.total() > 0) {
                    log.info("지원자 데이터 파기 roundId={} 합격자 {}명, 불합격·미제출자 {}명",
                            roundId, result.passedCount(), result.nonPassedCount());
                }
                total += result.total();
            } catch (Exception e) {
                log.error("지원자 데이터 파기 실패 (다음 실행 때 다시 시도) roundId={}", roundId, e);
            }
        }
        log.info("지원자 데이터 파기 완료: 총 {}명", total);
    }
}
