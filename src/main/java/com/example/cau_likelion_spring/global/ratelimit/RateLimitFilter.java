package com.example.cau_likelion_spring.global.ratelimit;

import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.global.exception.ErrorResponse;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * IP별 요청 횟수 제한 (토큰 버킷). 한도를 넘으면 429와 Retry-After(초)를 응답한다.
 *
 * - 모든 요청은 GLOBAL 한도에 세고, 인증·발송 계열 POST는 해당 한도에도 함께 센다.
 * - 클라이언트 IP는 nginx가 넣어 주는 X-Real-IP를 쓴다. X-Forwarded-For는 클라이언트가 값을 꾸며 보낼 수 있어서 쓰지 않는다
 *   (8080 포트는 서버 밖에서 직접 접근할 수 없어 X-Real-IP는 항상 nginx가 덮어쓴 값). 헤더가 없으면(로컬 실행) 연결 IP를 쓴다.
 * - CORS 사전 요청(OPTIONS)은 브라우저가 자동으로 보내는 요청이라 세지 않는다.
 * - 버킷은 메모리에만 두므로 서버를 재시작하면 초기화된다 (한도가 1분 단위라 영향 없음).
 * - 차단 로그는 같은 IP·한도마다 1분에 한 번만 남긴다 (공격 시 로그 폭증 방지).
 */
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

    static final String CLIENT_IP_HEADER = "X-Real-IP";

    private static final int MAX_TRACKED_KEYS = 10_000;
    private static final Duration IDLE_EXPIRY = Duration.ofMinutes(10);
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private static final List<PathPattern> AUTH_PATHS = parse(
            "/api/auth/**",
            "/api/recruitment/applicants",
            "/api/recruitment/applicants/login",
            "/api/recruitment/applicants/password-reset",
            "/api/recruitment/email-verifications/confirm");

    private static final List<PathPattern> SEND_PATHS = parse(
            "/api/recruitment/email-verifications",
            "/api/recruitment/subscribers");

    enum Policy { GLOBAL, AUTH, SEND }

    private final Map<Policy, Integer> limits;
    private final ObjectMapper objectMapper;
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(MAX_TRACKED_KEYS)
            .expireAfterAccess(IDLE_EXPIRY)
            .build();
    private final Cache<String, Boolean> blockLogged = Caffeine.newBuilder()
            .maximumSize(MAX_TRACKED_KEYS)
            .expireAfterWrite(WINDOW)
            .build();

    public RateLimitFilter(RateLimitProperties properties, ObjectMapper objectMapper) {
        this.limits = Map.of(
                Policy.GLOBAL, properties.globalPerMinute(),
                Policy.AUTH, properties.authPerMinute(),
                Policy.SEND, properties.sendPerMinute());
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String ip = clientIp(request);
        Policy specific = specificPolicy(request);
        // 좁은 한도부터 확인해서, 거절될 요청이 GLOBAL 토큰을 쓰지 않게 한다
        if (specific != null && rejected(specific, ip, request, response)) {
            return;
        }
        if (rejected(Policy.GLOBAL, ip, request, response)) {
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean rejected(Policy policy, String ip, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String key = policy + ":" + ip;
        Bucket bucket = buckets.get(key, k -> newBucket(limits.get(policy)));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return false;
        }

        long retryAfterSeconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
        if (blockLogged.asMap().putIfAbsent(key, Boolean.TRUE) == null) {
            log.warn("Rate limit exceeded: ip={}, policy={}, limitPerMinute={}, method={}, path={}",
                    ip, policy, limits.get(policy), request.getMethod(), request.getRequestURI());
        }
        writeTooManyRequests(response, retryAfterSeconds);
        return true;
    }

    private void writeTooManyRequests(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        ErrorCode errorCode = ErrorCode.TOO_MANY_REQUESTS;
        response.setStatus(errorCode.getHttpStatus().value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(ErrorResponse.of(errorCode)));
    }

    private Bucket newBucket(int perMinute) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(perMinute).refillGreedy(perMinute, WINDOW).build())
                .build();
    }

    private String clientIp(HttpServletRequest request) {
        String header = request.getHeader(CLIENT_IP_HEADER);
        return StringUtils.hasText(header) ? header.trim() : request.getRemoteAddr();
    }

    /** 인증·발송 계열 POST면 해당 한도를, 아니면 null (GLOBAL만 적용) */
    private Policy specificPolicy(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return null;
        }
        PathContainer path = PathContainer.parsePath(request.getRequestURI());
        if (SEND_PATHS.stream().anyMatch(pattern -> pattern.matches(path))) {
            return Policy.SEND;
        }
        if (AUTH_PATHS.stream().anyMatch(pattern -> pattern.matches(path))) {
            return Policy.AUTH;
        }
        return null;
    }

    private static List<PathPattern> parse(String... patterns) {
        return Arrays.stream(patterns).map(PathPatternParser.defaultInstance::parse).toList();
    }
}
