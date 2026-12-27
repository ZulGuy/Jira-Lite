package com.studying.backendservice.configurations;

import com.studying.backendservice.exceptions.ConflictException;
import jakarta.persistence.EntityNotFoundException;
import java.nio.file.AccessDeniedException;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@Slf4j
@RequiredArgsConstructor
@RestControllerAdvice
public class CommonExceptionHandler extends ResponseEntityExceptionHandler {

  @ExceptionHandler(EntityNotFoundException.class)
  public ResponseEntity<Object> handleEntityNotFoundException(Exception ex, WebRequest request) {
    return ResponseEntity.status(404).body(message(ex, "Not found"));
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<Object> handleAccessDeniedException(Exception ex, WebRequest request) {
    return ResponseEntity.status(403).body(message(ex, "Access denied"));
  }

  // Thrown by @PreAuthorize; without this handler the catch-all below turns a denial into a 500.
  @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
  public ResponseEntity<Object> handleAuthorizationDenied() {
    return ResponseEntity.status(403).build();
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Object> handleIllegalArgumentException(Exception ex, WebRequest request) {
    return ResponseEntity.badRequest().body(message(ex, "Bad request"));
  }

  @ExceptionHandler(ConflictException.class)
  public ResponseEntity<Object> handleConflictException(Exception ex, WebRequest request) {
    return ResponseEntity.status(409).body(message(ex, "Conflict"));
  }

  // Wrong password, disabled account and unknown email all answer the same way, so the response
  // does not reveal which accounts exist.
  @ExceptionHandler(AuthenticationException.class)
  public ResponseEntity<Object> handleAuthenticationException(Exception ex, WebRequest request) {
    return ResponseEntity.status(401).body(Map.of("message", "Invalid email or password"));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<Object> handleOtherExceptions(Exception ex, WebRequest request) {
    log.error("Unhandled exception", ex);
    return ResponseEntity.internalServerError().body(Map.of("message", "Internal server error"));
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    String text =
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + ": " + error.getDefaultMessage())
            .sorted()
            .distinct()
            .collect(Collectors.joining("; "));
    return ResponseEntity.badRequest().body(Map.of("message", text));
  }

  // Constraints on request parameters (not on a @RequestBody object) end up here.
  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    String text =
        ex.getParameterValidationResults().stream()
            .flatMap(
                result ->
                    result.getResolvableErrors().stream()
                        .map(
                            error ->
                                result.getMethodParameter().getParameterName()
                                    + ": "
                                    + error.getDefaultMessage()))
            .sorted()
            .collect(Collectors.joining("; "));
    return ResponseEntity.status(status).body(Map.of("message", text));
  }

  private static Map<String, String> message(Exception ex, String fallback) {
    String text = ex.getMessage();
    return Map.of("message", text == null || text.isBlank() ? fallback : text);
  }
}
