package com.studying.backendservice.configurations;

import static org.assertj.core.api.Assertions.assertThat;

import com.studying.backendservice.exceptions.ConflictException;
import jakarta.persistence.EntityNotFoundException;
import java.nio.file.AccessDeniedException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;

class CommonExceptionHandlerTests {

  private final CommonExceptionHandler handler = new CommonExceptionHandler();

  @Test
  void notFoundReturnsMessageOnly() {
    ResponseEntity<Object> response =
        handler.handleEntityNotFoundException(new EntityNotFoundException("Task not found"), null);

    assertThat(response.getStatusCode().value()).isEqualTo(404);
    assertThat(response.getBody()).isEqualTo(Map.of("message", "Task not found"));
  }

  @Test
  void badRequestReturnsMessageOnly() {
    ResponseEntity<Object> response =
        handler.handleIllegalArgumentException(new IllegalArgumentException("Invalid token"), null);

    assertThat(response.getStatusCode().value()).isEqualTo(400);
    assertThat(response.getBody()).isEqualTo(Map.of("message", "Invalid token"));
  }

  @Test
  void accessDeniedReturnsMessageOnly() {
    ResponseEntity<Object> response =
        handler.handleAccessDeniedException(new AccessDeniedException("no access"), null);

    assertThat(response.getStatusCode().value()).isEqualTo(403);
    assertThat(response.getBody()).isEqualTo(Map.of("message", "no access"));
  }

  @Test
  void unexpectedErrorHidesInternalDetails() {
    ResponseEntity<Object> response =
        handler.handleOtherExceptions(
            new RuntimeException("jdbc:postgresql://db/jira_lite password rejected"), null);

    assertThat(response.getStatusCode().value()).isEqualTo(500);
    assertThat(response.getBody()).isEqualTo(Map.of("message", "Internal server error"));
  }

  @Test
  void missingMessageFallsBackToFixedText() {
    assertThat(handler.handleEntityNotFoundException(new EntityNotFoundException(), null).getBody())
        .isEqualTo(Map.of("message", "Not found"));
    assertThat(
            handler.handleIllegalArgumentException(new IllegalArgumentException(), null).getBody())
        .isEqualTo(Map.of("message", "Bad request"));
    assertThat(handler.handleAccessDeniedException(new AccessDeniedException(null), null).getBody())
        .isEqualTo(Map.of("message", "Access denied"));
  }

  @Test
  void blankMessageFallsBackToFixedText() {
    assertThat(
            handler
                .handleIllegalArgumentException(new IllegalArgumentException("  "), null)
                .getBody())
        .isEqualTo(Map.of("message", "Bad request"));
  }

  @Test
  void conflictReturnsMessageOnly() {
    ResponseEntity<Object> response =
        handler.handleConflictException(
            new ConflictException("A user with this email is already registered."), null);

    assertThat(response.getStatusCode().value()).isEqualTo(409);
    assertThat(response.getBody())
        .isEqualTo(Map.of("message", "A user with this email is already registered."));
  }

  @Test
  void conflictWithoutMessageFallsBackToFixedText() {
    assertThat(handler.handleConflictException(new ConflictException(null), null).getBody())
        .isEqualTo(Map.of("message", "Conflict"));
  }

  @Test
  void plainIllegalStateExceptionIsNotTreatedAsConflict() {
    ResponseEntity<Object> response =
        handler.handleOtherExceptions(new IllegalStateException("framework internals"), null);

    assertThat(response.getStatusCode().value()).isEqualTo(500);
    assertThat(response.getBody()).isEqualTo(Map.of("message", "Internal server error"));
  }

  @Test
  void authenticationFailureIsUnauthorizedWithAGenericMessage() {
    ResponseEntity<Object> response =
        handler.handleAuthenticationException(new BadCredentialsException("Bad credentials"), null);

    assertThat(response.getStatusCode().value()).isEqualTo(401);
    assertThat(response.getBody()).isEqualTo(Map.of("message", "Invalid email or password"));
  }
}
