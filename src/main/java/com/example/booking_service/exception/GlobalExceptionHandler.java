package com.example.booking_service.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(SeatUnavailableException.class)
    public ResponseEntity<?> handleSeatUnavailable(SeatUnavailableException ex) {
        return ResponseEntity.status(409)
                .body(Map.of("error", ex.getMessage()));
    }
}
