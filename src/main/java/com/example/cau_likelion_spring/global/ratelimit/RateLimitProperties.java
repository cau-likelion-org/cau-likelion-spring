package com.example.cau_likelion_spring.global.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** IP별 요청 횟수 제한 설정 (application.yml의 rate-limit). 한도는 모두 1분당 요청 수 */
@ConfigurationProperties("rate-limit")
public record RateLimitProperties(
        boolean enabled,
        int globalPerMinute,
        int authPerMinute,
        int sendPerMinute
) {
}
