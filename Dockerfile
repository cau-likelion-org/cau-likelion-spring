# 1단계: Gradle로 Spring Boot JAR 빌드
FROM eclipse-temurin:17-jdk AS builder

WORKDIR /app

COPY gradlew .
COPY gradle ./gradle
COPY build.gradle .
COPY settings.gradle .

RUN chmod +x gradlew

# 소스 복사
COPY src ./src

# 테스트를 제외하고 실행 가능한 JAR 생성
RUN ./gradlew clean bootJar --no-daemon -x test


# 2단계: 생성된 JAR만 실행
FROM eclipse-temurin:17-jre

WORKDIR /app

COPY --from=builder /app/build/libs/*.jar app.jar

EXPOSE 8080

# 컨테이너 메모리 한도(docker-compose.prod.yml의 mem_limit)보다 항상 작게 유지해야 함 -
# 힙(-Xmx) 밖에서 쓰는 메타스페이스/스레드 스택/AWS SDK 통신 버퍼 등을 위한 여유를 남겨둔다.
# 이 상한이 없으면 JVM이 계속 늘어나다 컨테이너 한도를 넘겨 리눅스 OOM Killer에 의해
# 프로세스가 예외 없이 강제 종료될 수 있다 (애플리케이션 레벨의 정상적인 OutOfMemoryError로 막기 위함).
#
# 메모리 배분 (부하 테스트 실측 기반, #251)
#   컨테이너 700MB = 힙 300MB + 힙 외 약 330MB + 여유
#   - 힙: 최대 부하에서 실제 사용 약 190MB (살아 있는 데이터 100MB 미만) → 400MB에서 300MB로 낮춤
#   - 힙 외: 스레드 228개의 스택·malloc 영역 때문에 약 445MB까지 커졌던 것을
#     Tomcat 스레드 100(application.yml), 스택 512KB, malloc 영역 2개로 약 330MB까지 줄임
# - MALLOC_ARENA_MAX=2: glibc가 스레드마다 메모리 영역을 따로 잡아 반납되지 않고 남는 것 방지
# - -Xss512k: 스레드 스택 1MB → 512KB
# - -XX:+ExitOnOutOfMemoryError: 힙이 부족하면 반쯤 죽은 채 버티지 않고 종료 → Docker가 재시작
ENV MALLOC_ARENA_MAX=2
ENTRYPOINT ["java", "-Xmx300m", "-Xss512k", "-XX:+ExitOnOutOfMemoryError", "-Duser.timezone=Asia/Seoul", "-jar", "app.jar"]