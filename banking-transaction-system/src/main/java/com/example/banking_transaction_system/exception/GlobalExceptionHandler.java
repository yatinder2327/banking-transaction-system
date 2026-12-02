package com.example.banking_transaction_system.exception;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public record ErrorResponse(
        LocalDateTime timestamp,
        int status,
        String error,
        String errorCategory,
        String message,
        String path
    ) {}

    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleAccountNotFound(
            AccountNotFoundException ex, HttpServletRequest request) {
        log.warn("Account lookup failed: category={} message={} path={}",
            ex.getErrorCategory(), ex.getMessage(), request.getRequestURI());
        return build(HttpStatus.NOT_FOUND, ex.getErrorCategory(), ex.getMessage(), request);
    }

    @ExceptionHandler(DuplicateTransactionException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateTransaction(
            DuplicateTransactionException ex, HttpServletRequest request) {
        log.warn("Duplicate transaction blocked: category={} message={} path={}",
            ex.getErrorCategory(), ex.getMessage(), request.getRequestURI());
        return build(HttpStatus.CONFLICT, ex.getErrorCategory(), ex.getMessage(), request);
    }

    @ExceptionHandler(InsufficientBalanceException.class)
    public ResponseEntity<ErrorResponse> handleInsufficientBalance(
            InsufficientBalanceException ex, HttpServletRequest request) {
        log.warn("Insufficient balance: category={} message={} path={}",
            ex.getErrorCategory(), ex.getMessage(), request.getRequestURI());
        return build(HttpStatus.BAD_REQUEST, ex.getErrorCategory(), ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidTransactionException.class)
    public ResponseEntity<ErrorResponse> handleInvalidTransaction(
            InvalidTransactionException ex, HttpServletRequest request) {
        log.warn("Invalid transaction: category={} message={} path={}",
            ex.getErrorCategory(), ex.getMessage(), request.getRequestURI());
        return build(HttpStatus.BAD_REQUEST, ex.getErrorCategory(), ex.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
            .map(err -> err.getField() + ": " + err.getDefaultMessage())
            .collect(Collectors.joining("; "));
        log.warn("Validation failed: category=VALIDATION_ERROR message={} path={}",
            message, request.getRequestURI());
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message, request);
    }

    private ResponseEntity<ErrorResponse> build(
            HttpStatus status, String category, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(new ErrorResponse(
            LocalDateTime.now(),
            status.value(),
            status.getReasonPhrase(),
            category,
            message,
            request.getRequestURI()
        ));
    }
}
