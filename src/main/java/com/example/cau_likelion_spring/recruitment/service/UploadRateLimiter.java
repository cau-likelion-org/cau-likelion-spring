package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 지원자별 파일 업로드 주소 발급 횟수 제한 (토큰 바구니, 서버 메모리).
 *
 * 업로드 주소 하나로 S3에 파일 하나(최대 30MB)를 올릴 수 있어서, 발급을 무한 반복하면 S3에 파일이 계속 쌓인다.
 * 지원자마다 바구니를 두고 발급 1번에 토큰 1개를 쓴다.
 * - 바구니 최대 20개 (처음엔 가득) → 정상 지원자(캡처 1 + 포트폴리오 1~2, 파일 몇 번 교체)는 걸리지 않음
 * - 30초마다 1개씩 다시 채워짐 (10분이면 전부 회복) → 다 써도 완전히 막히지 않고, 반복 발급은 30초에 1번으로 묶임
 * - 토큰이 없으면 429 + 다시 가능한 시간 안내
 *
 * 서버가 한 대라 Redis 없이 메모리에 둔다 (서버를 여러 대로 늘리면 Bucket4j의 Redis 저장소로 바꾸면 됨).
 * 서버가 재시작되면 바구니가 초기화된다 (가득 찬 상태로 다시 시작, 문제없음).
 */
@Slf4j
@Component
public class UploadRateLimiter {

    private final Map<Long, Bucket> buckets = new ConcurrentHashMap<>();
    private final long capacity;
    private final Duration refillPeriod;

    public UploadRateLimiter(
            @Value("${app.rate-limit.upload.capacity:20}") long capacity,
            @Value("${app.rate-limit.upload.refill-period:30s}") Duration refillPeriod) {
        this.capacity = capacity;
        this.refillPeriod = refillPeriod;
    }

    /** 발급 1회분 토큰을 쓴다. 남은 토큰이 없으면 429 */
    public void consume(Long applicantId) {
        ConsumptionProbe probe = buckets.computeIfAbsent(applicantId, id -> newBucket())
                .tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return;
        }
        long waitSeconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
        log.warn("[RateLimit] 업로드 주소 발급 횟수 초과 applicantId={} waitSeconds={}", applicantId, waitSeconds);
        throw new CustomException(ErrorCode.RECRUITMENT_UPLOAD_TOO_MANY_REQUESTS,
                "업로드 요청이 너무 많습니다. " + waitSeconds + "초 후 다시 시도해주세요.");
    }

    /**
     * 다 채워진(= 한동안 쓰지 않은) 바구니를 지운다. 다시 요청하면 가득 찬 새 바구니가 만들어지므로 동작은 같다.
     * 지원자 수만큼 바구니가 메모리에 쌓이지 않게 하기 위함.
     */
    @Scheduled(fixedDelayString = "${app.rate-limit.upload.cleanup-interval:10m}")
    public void removeFullBuckets() {
        int before = buckets.size();
        buckets.entrySet().removeIf(entry -> entry.getValue().getAvailableTokens() >= capacity);
        int removed = before - buckets.size();
        if (removed > 0) {
            log.debug("[RateLimit] 다 채워진 업로드 바구니 {}개 정리, 남은 바구니 {}개", removed, buckets.size());
        }
    }

    private Bucket newBucket() {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillGreedy(1, refillPeriod)
                        .build())
                .build();
    }
}
