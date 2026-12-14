package com.liontech.reservation.global.exception;

import java.time.LocalDateTime;
import java.util.List;

public record ErrorResponse(
        int status, String code, String message, String path,
        LocalDateTime timestamp, List<FieldError> errors) {

    public record FieldError(String field, Object rejectedValue, String reason) {}

    public static ErrorResponse of(ErrorCode ec, String path) {
        return of(ec, path, List.of());
    }

    public static ErrorResponse of(ErrorCode ec, String path, List<FieldError> errors) {
        return new ErrorResponse(ec.getStatus().value(), ec.name(), ec.getMessage(),
                path, LocalDateTime.now(), errors);
    }
}