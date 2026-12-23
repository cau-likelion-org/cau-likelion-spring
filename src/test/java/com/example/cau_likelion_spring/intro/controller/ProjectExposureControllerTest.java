package com.example.cau_likelion_spring.intro.controller;

import com.example.cau_likelion_spring.global.config.SecurityConfig;
import com.example.cau_likelion_spring.global.jwt.JwtAuthenticationFilter;
import com.example.cau_likelion_spring.global.jwt.JwtTokenProvider;
import com.example.cau_likelion_spring.intro.service.ProjectExposureService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 노출 프로젝트 조회는 로그인 없이 열리고, 노출 지정은 계속 로그인이 필요한지 확인 */
@WebMvcTest(controllers = ProjectExposureController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
        "jwt.secret=test-secret-key-for-jwt-token-provider-test-0123456789",
        "jwt.access-token-expiration=1h",
        "jwt.refresh-token-expiration=14d",
        "jwt.signup-token-expiration=10m",
        "jwt.applicant-token-expiration=6h",
        "jwt.email-verification-token-expiration=30m",
        "app.frontend-base-url=http://localhost:3000"
})
class ProjectExposureControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProjectExposureService projectExposureService;

    /** SecurityConfigApplicantTokenTest와 같은 이유로 Security 체인 밖 필터 등록을 끈다 */
    @TestConfiguration
    static class DisableServletFilterRegistration {
        @Bean
        FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {
            FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
            registration.setEnabled(false);
            return registration;
        }
    }

    @Test
    void 노출_프로젝트_조회는_토큰_없이_할_수_있다() throws Exception {
        given(projectExposureService.getExposedProjects()).willReturn(List.of());

        mockMvc.perform(get("/api/admin/landing/projects"))
                .andExpect(status().isOk());
    }

    @Test
    void 노출_프로젝트_지정은_토큰이_없으면_401() throws Exception {
        mockMvc.perform(put("/api/admin/landing/projects/exposure")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exposedProjectIds\":[1]}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(projectExposureService);
    }
}
