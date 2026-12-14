package com.liontech.reservation.global.config;

import com.liontech.reservation.user.domain.Role;
import com.liontech.reservation.user.repository.UserRepository;
import com.liontech.reservation.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class SeedDataRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed.admin-email}") private String adminEmail;
    @Value("${app.seed.admin-password}") private String adminPassword;
    @Value("${app.seed.user-email}") private String userEmail;
    @Value("${app.seed.user-password}") private String userPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        createIfAbsent(adminEmail, adminPassword, "관리자", Role.ADMIN);
        createIfAbsent(userEmail, userPassword, "테스트직원", Role.USER);
    }

    private void createIfAbsent(String email, String rawPw, String name, Role role) {
        if (userRepository.existsByEmail(email)) return;
        userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(rawPw))
                .name(name)
                .role(role)
                .build());
    }
}