package com.liontech.reservation.auth.service;

import com.liontech.reservation.auth.dto.LoginRequest;
import com.liontech.reservation.auth.dto.SignupRequest;
import com.liontech.reservation.auth.dto.UserResponse;
import com.liontech.reservation.global.exception.BusinessException;
import com.liontech.reservation.global.exception.ErrorCode;
import com.liontech.reservation.user.domain.Role;
import com.liontech.reservation.user.domain.User;
import com.liontech.reservation.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;

    @Transactional
    public UserResponse signup(SignupRequest req) {
        if (userRepository.existsByEmail(req.email())) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
        String employeeNo = StringUtils.hasText(req.employeeNo()) ? req.employeeNo() : null;
        if (employeeNo != null && userRepository.existsByEmployeeNo(employeeNo)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMPLOYEE_NO);
        }
        User user = userRepository.save(User.builder()
                .email(req.email())
                .password(passwordEncoder.encode(req.password()))
                .name(req.name())
                .employeeNo(employeeNo)
                .role(Role.USER)
                .build());
        return UserResponse.from(user);
    }

    public UserResponse login(LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.email(), req.password()));
        } catch (AuthenticationException e) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        // 세션 고정 공격 방지: 기존 세션이 있으면 ID 교체
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        User user = userRepository.findByEmail(req.email())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        return UserResponse.from(user);
    }
}