package com.example.cau_likelion_spring.global.config;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 비밀번호 해시 계산(BCrypt)을 동시에 정해진 개수까지만 하도록 줄 세우는 PasswordEncoder.
 *
 * BCrypt는 일부러 무겁게 만든 계산이라, 결과 공개 순간처럼 로그인이 몰리면 수백 개 스레드가 동시에 계산하며
 * CPU(운영 t3.micro는 2개)를 서로 나눠 쓰다 모두 늦게 끝나고, 결과 조회 같은 가벼운 요청까지 CPU를 못 받아 같이 느려진다.
 * 동시 계산 수를 CPU 수 정도로 제한하면 나머지는 CPU를 쓰지 않고 줄 서서 기다리므로
 * 먼저 온 요청부터 차례로 끝나고, 다른 요청이 CPU를 쓸 틈이 생긴다 (부하 테스트로 확인, #251).
 *
 * - 공정(fair) 세마포어라 먼저 온 순서대로 계산한다
 * - 대기 한도를 넘기면 503 (스레드가 무한히 묶이지 않게)
 * - 계산 자체는 감싼 PasswordEncoder(BCrypt) 그대로라 저장된 비밀번호와 호환된다
 * 지원자 로그인·회원가입·비밀번호 재설정이 이 빈을 쓴다 (운영진은 구글 로그인이라 무관).
 */
@Slf4j
public class ConcurrencyLimitedPasswordEncoder implements PasswordEncoder {

    private final PasswordEncoder delegate;
    private final Semaphore semaphore;
    private final Duration waitTimeout;

    public ConcurrencyLimitedPasswordEncoder(PasswordEncoder delegate, int maxConcurrent, Duration waitTimeout) {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("maxConcurrent는 1 이상이어야 합니다. maxConcurrent=" + maxConcurrent);
        }
        this.delegate = delegate;
        this.semaphore = new Semaphore(maxConcurrent, true);
        this.waitTimeout = waitTimeout;
    }

    @Override
    public String encode(CharSequence rawPassword) {
        return limited(() -> delegate.encode(rawPassword));
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return limited(() -> delegate.matches(rawPassword, encodedPassword));
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    private <T> T limited(Supplier<T> task) {
        boolean acquired;
        try {
            acquired = semaphore.tryAcquire(waitTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CustomException(ErrorCode.PASSWORD_CHECK_BUSY);
        }
        if (!acquired) {
            log.warn("[PasswordEncoder] 비밀번호 확인 대기 한도({}ms) 초과, 대기 중 {}건",
                    waitTimeout.toMillis(), semaphore.getQueueLength());
            throw new CustomException(ErrorCode.PASSWORD_CHECK_BUSY);
        }
        try {
            return task.get();
        } finally {
            semaphore.release();
        }
    }
}
