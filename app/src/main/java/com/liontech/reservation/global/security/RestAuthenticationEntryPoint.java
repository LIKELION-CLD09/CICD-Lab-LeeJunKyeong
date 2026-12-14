package com.liontech.reservation.global.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.liontech.reservation.global.exception.ErrorCode;
import com.liontech.reservation.global.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 인증되지 않은 요청(세션 없음/만료)에 대한 401 응답 처리기.
 *
 * <p>Security 필터 단계에서 발생하는 예외는 @RestControllerAdvice까지 도달하지 않으므로,
 * 여기서 직접 공통 에러 형식(ErrorResponse)으로 응답 본문을 작성한다.
 */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    // Spring이 등록한 ObjectMapper를 주입받아 LocalDateTime 직렬화 설정을 그대로 사용
    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        ErrorCode errorCode = ErrorCode.UNAUTHORIZED;

        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name()); // 한글 메시지 깨짐 방지

        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(errorCode, request.getRequestURI()));
    }
}