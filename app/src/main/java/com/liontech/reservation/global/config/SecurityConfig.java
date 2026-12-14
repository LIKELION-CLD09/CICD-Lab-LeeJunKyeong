package com.liontech.reservation.global.config;

import com.liontech.reservation.global.security.RestAccessDeniedHandler;
import com.liontech.reservation.global.security.RestAuthenticationEntryPoint;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * 세션 기반 인증 및 URL 단위 인가 설정.
 *
 * <ul>
 *   <li>회원가입/로그인: 비로그인 허용</li>
 *   <li>/api/admin/**: ADMIN 전용 (역할 계층 없음, requirements FR-RSV-10)</li>
 *   <li>그 외 모든 API: 로그인 필요</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    /** 비밀번호 단방향 해시(BCrypt). 회원가입·시드 계정 생성·로그인 검증에 공통 사용. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** AuthService에서 직접 로그인 처리를 하기 위해 AuthenticationManager를 빈으로 노출. */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /** 로그인 결과(SecurityContext)를 HttpSession에 저장·조회하는 저장소. */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // REST API + SameSite=Strict 쿠키 정책으로 CSRF 토큰은 사용하지 않음 (requirements 6.1)
                .csrf(csrf -> csrf.disable())
                // 기본 로그인 폼·Basic 인증 비활성화 → JSON 로그인 API만 사용
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .securityContext(sc -> sc.securityContextRepository(securityContextRepository()))

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/login").permitAll()
                        // 컨트롤러 예외가 /error로 포워드될 때 401로 덮어쓰이지 않도록 허용
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/actuator/health", "/actuator/info", "/api/version").permitAll()
                        // ... 기존 permitAll(로그인, 회원가입, swagger 등) ...
                        .anyRequest().authenticated())

                // 401/403을 HTML이 아닌 공통 JSON 에러 형식으로 응답
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));

        return http.build();
    }
}