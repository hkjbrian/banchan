package com.banchan.server.common;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException e) {
        return toResponse(e.getErrorCode());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        BindingResult bindingResult = e.getBindingResult();
        List<ErrorResponse.FieldError> fieldErrors = bindingResult.getAllErrors().stream()
                .map(error -> toFieldError(bindingResult, error))
                .toList();
        return ResponseEntity
                .status(CommonErrorCode.INVALID_INPUT.status())
                .body(ErrorResponse.of(CommonErrorCode.INVALID_INPUT, fieldErrors));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException e) {
        List<ErrorResponse.FieldError> fieldErrors = e.getConstraintViolations().stream()
                .map(violation -> {
                    String field = violation.getPropertyPath().toString();
                    int lastDot = field.lastIndexOf('.');
                    if (lastDot >= 0) {
                        field = field.substring(lastDot + 1);
                    }
                    return ErrorResponse.FieldError.of(field, violation.getMessage());
                })
                .toList();
        return ResponseEntity
                .status(CommonErrorCode.INVALID_INPUT.status())
                .body(ErrorResponse.of(CommonErrorCode.INVALID_INPUT, fieldErrors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
        return toResponse(CommonErrorCode.INVALID_INPUT);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException e) {
        return toResponse(CommonErrorCode.UNAUTHORIZED);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        return toResponse(CommonErrorCode.FORBIDDEN);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return toResponse(CommonErrorCode.INVALID_INPUT);
    }

    /** 동시 요청 경합(유니크·FK 위반)과 락 실패(타임아웃·데드락)는 재시도하면 되는 충돌로 답한다. */
    @ExceptionHandler({DataIntegrityViolationException.class, PessimisticLockingFailureException.class,
            CannotAcquireLockException.class})
    public ResponseEntity<ErrorResponse> handleConflict(Exception e) {
        // 메시지에 입력값(전화번호 등)이 섞일 수 있어 예외 종류만 남긴다.
        log.warn("Concurrency conflict: {}", e.getClass().getSimpleName());
        return toResponse(CommonErrorCode.CONFLICT);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse springError
                && springError.getStatusCode().is4xxClientError()) {
            return toClientErrorResponse(springError);
        }
        log.error("Unhandled exception occurred", e);
        return toResponse(CommonErrorCode.INTERNAL_ERROR);
    }

    /** Spring MVC가 스스로 판단한 4xx(405, 404, 415, 누락 파라미터 등)는 상태를 보존한다. */
    private ResponseEntity<ErrorResponse> toClientErrorResponse(org.springframework.web.ErrorResponse e) {
        HttpStatusCode statusCode = e.getStatusCode();
        ErrorCode errorCode = switch (statusCode.value()) {
            case 404 -> CommonErrorCode.NOT_FOUND;
            case 405 -> CommonErrorCode.METHOD_NOT_ALLOWED;
            case 415 -> CommonErrorCode.UNSUPPORTED_MEDIA_TYPE;
            default -> CommonErrorCode.INVALID_INPUT;
        };
        return ResponseEntity
                .status(statusCode)
                .headers(e.getHeaders())
                .body(ErrorResponse.of(errorCode));
    }

    private ResponseEntity<ErrorResponse> toResponse(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.status()).body(ErrorResponse.of(errorCode));
    }

    private ErrorResponse.FieldError toFieldError(BindingResult bindingResult, ObjectError error) {
        if (error instanceof org.springframework.validation.FieldError fieldError) {
            return ErrorResponse.FieldError.of(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return ErrorResponse.FieldError.of(bindingResult.getObjectName(), error.getDefaultMessage());
    }
}
