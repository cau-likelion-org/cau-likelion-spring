package com.example.cau_likelion_spring.global.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void 없는_경로_요청은_500이_아니라_404로_응답한다() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        NoResourceFoundException e = new NoResourceFoundException(HttpMethod.GET, "/api/health", "api/health");

        ResponseEntity<ErrorResponse> response = handler.handleNoResourceFound(e, request);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(response.getBody().getCode()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void 읽을_수_없는_요청_본문은_500이_아니라_400으로_응답한다() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/recruitment/applicants/login");
        HttpMessageNotReadableException e = new HttpMessageNotReadableException("JSON parse error", new MockHttpInputMessage(new byte[0]));

        ResponseEntity<ErrorResponse> response = handler.handleHttpMessageNotReadable(e, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().getCode()).isEqualTo("INVALID_REQUEST_BODY");
    }
}
