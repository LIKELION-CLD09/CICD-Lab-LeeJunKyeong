package com.liontech.reservation.user.controller;

import com.liontech.reservation.auth.dto.UserResponse;
import com.liontech.reservation.global.exception.BusinessException;
import com.liontech.reservation.global.exception.ErrorCode;
import com.liontech.reservation.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserDetails principal) {
        if (principal == null) {   // 3단계 전까지 임시 방어
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return userRepository.findByEmail(principal.getUsername())
                .map(UserResponse::from)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }
}