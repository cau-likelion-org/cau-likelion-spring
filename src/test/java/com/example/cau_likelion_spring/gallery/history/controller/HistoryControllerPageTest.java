package com.example.cau_likelion_spring.gallery.history.controller;

import com.example.cau_likelion_spring.gallery.history.service.HistoryService;
import com.example.cau_likelion_spring.global.config.SecurityConfig;
import com.example.cau_likelion_spring.global.dto.PageResponse;
import com.example.cau_likelion_spring.global.jwt.JwtAuthenticationFilter;
import com.example.cau_likelion_spring.global.jwt.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 목록 API가 page·size를 받아 1부터 시작하는 페이지로 처리하고, 잘못된 값은 400으로 응답하는지 확인 (추억 목록으로 대표 확인) */
@WebMvcTest(controllers = HistoryController.class)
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
class HistoryControllerPageTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HistoryService historyService;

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
    void page와_size를_생략하면_1페이지_32개로_조회한다() throws Exception {
        given(historyService.getList(any(), any())).willReturn(new PageResponse<>(List.of(), 1, 32, 0, 0, false));

        mockMvc.perform(get("/api/gallery/histories"))
                .andExpect(status().isOk());

        verify(historyService).getList(null, PageRequest.of(0, 32));
    }

    @Test
    void 요청한_페이지를_0부터_시작하는_번호로_바꿔_조회하고_페이지_정보를_함께_응답한다() throws Exception {
        given(historyService.getList(any(), any())).willReturn(new PageResponse<>(List.of(), 2, 5, 12, 3, true));

        mockMvc.perform(get("/api/gallery/histories").param("page", "2").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(12))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));

        verify(historyService).getList(null, PageRequest.of(1, 5));
    }

    @Test
    void 기수_번호로_거르면_그_값을_서비스에_넘긴다() throws Exception {
        given(historyService.getList(any(), any())).willReturn(new PageResponse<>(List.of(), 1, 32, 0, 0, false));

        mockMvc.perform(get("/api/gallery/histories").param("generationNumber", "13"))
                .andExpect(status().isOk());

        verify(historyService).getList(13, PageRequest.of(0, 32));
    }

    @ParameterizedTest
    @CsvSource({"0, 10", "1, 0", "1, 101"})
    void page나_size가_범위를_벗어나면_400(String page, String size) throws Exception {
        mockMvc.perform(get("/api/gallery/histories").param("page", page).param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        verifyNoInteractions(historyService);
    }
}
