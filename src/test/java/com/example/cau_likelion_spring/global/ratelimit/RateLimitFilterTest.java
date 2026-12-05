package com.example.cau_likelion_spring.global.ratelimit;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private static final int GLOBAL = 3;
    private static final int AUTH = 2;
    private static final int SEND = 1;

    private RateLimitFilter filter;

    @BeforeEach
    void setUp() {
        filter = new RateLimitFilter(new RateLimitProperties(true, GLOBAL, AUTH, SEND), JsonMapper.builder().build());
    }

    @Test
    void 전체_한도까지는_통과하고_넘으면_429와_Retry_After를_준다() throws Exception {
        for (int i = 0; i < GLOBAL; i++) {
            assertThat(send("GET", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse blocked = send("GET", "/api/projects", "1.1.1.1");

        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(Long.parseLong(blocked.getHeader("Retry-After"))).isPositive();
        assertThat(blocked.getContentAsString()).contains("\"code\":\"TOO_MANY_REQUESTS\"");
    }

    @Test
    void 없는_경로도_전체_한도에_센다() throws Exception {
        for (int i = 0; i < GLOBAL; i++) {
            send("GET", "/.env", "1.1.1.1");
        }

        assertThat(send("GET", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(429);
    }

    @Test
    void IP가_다르면_따로_센다() throws Exception {
        for (int i = 0; i < GLOBAL; i++) {
            send("GET", "/api/projects", "1.1.1.1");
        }

        assertThat(send("GET", "/api/projects", "2.2.2.2").getStatus()).isEqualTo(200);
    }

    @Test
    void X_Real_IP가_없으면_연결_IP로_센다() throws Exception {
        for (int i = 0; i < GLOBAL; i++) {
            send("GET", "/api/projects", null);
        }

        assertThat(send("GET", "/api/projects", null).getStatus()).isEqualTo(429);
        assertThat(send("GET", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void X_Forwarded_For는_무시한다() throws Exception {
        for (int i = 0; i < GLOBAL; i++) {
            MockHttpServletRequest request = request("GET", "/api/projects", "1.1.1.1");
            request.addHeader("X-Forwarded-For", "9.9.9." + i);
            filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        }

        assertThat(send("GET", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(429);
    }

    @Test
    void 인증_계열_POST는_인증_한도를_넘으면_429() throws Exception {
        for (int i = 0; i < AUTH; i++) {
            assertThat(send("POST", "/api/recruitment/applicants/login", "1.1.1.1").getStatus()).isEqualTo(200);
        }

        assertThat(send("POST", "/api/recruitment/applicants/login", "1.1.1.1").getStatus()).isEqualTo(429);
        // 인증 한도에 걸린 요청은 전체 한도를 쓰지 않아서 다른 API는 아직 남아 있다 (전체 3 - 로그인 성공 2 = 1)
        assertThat(send("GET", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void 인증번호_발송과_확인은_다른_한도로_센다() throws Exception {
        assertThat(send("POST", "/api/recruitment/email-verifications", "1.1.1.1").getStatus()).isEqualTo(200);
        assertThat(send("POST", "/api/recruitment/email-verifications", "1.1.1.1").getStatus()).isEqualTo(429);

        assertThat(send("POST", "/api/recruitment/email-verifications/confirm", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void 모집_알림_신청은_발송_한도로_센다() throws Exception {
        assertThat(send("POST", "/api/recruitment/subscribers", "1.1.1.1").getStatus()).isEqualTo(200);
        assertThat(send("POST", "/api/recruitment/subscribers", "1.1.1.1").getStatus()).isEqualTo(429);
        // 같은 경로라도 GET은 발송 한도가 아니다
        assertThat(send("GET", "/api/recruitment/subscribers", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void OPTIONS_요청은_세지_않는다() throws Exception {
        for (int i = 0; i < GLOBAL * 2; i++) {
            assertThat(send("OPTIONS", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(200);
        }

        assertThat(send("GET", "/api/projects", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse send(String method, String uri, String realIp) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = new MockFilterChain();
        filter.doFilter(request(method, uri, realIp), response, chain);
        return response;
    }

    private MockHttpServletRequest request(String method, String uri, String realIp) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr("127.0.0.1");
        if (realIp != null) {
            request.addHeader(RateLimitFilter.CLIENT_IP_HEADER, realIp);
        }
        return request;
    }
}
