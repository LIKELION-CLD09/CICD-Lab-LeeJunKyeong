package com.liontech.reservation.auth.dto;

import com.liontech.reservation.user.domain.Role;
import com.liontech.reservation.user.domain.User;

public record UserResponse(Long id, String email, String name, String employeeNo, Role role) {
    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getName(), u.getEmployeeNo(), u.getRole());
    }
}