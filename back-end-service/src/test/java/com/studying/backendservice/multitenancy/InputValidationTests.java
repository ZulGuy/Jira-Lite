package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Invalid emails and passwords are rejected with 400 and a message naming the field. */
@AutoConfigureMockMvc
class InputValidationTests extends AbstractTenantIntegrationTest {

  private static final String REGISTER = "/api/auth/register";
  private static final String LOGIN = "/api/auth/login";
  private static final String RESET = "/api/auth/reset-password";
  private static final String INVITATION = "/api/invitations/register?token=any-token";
  private static final String FORGOT = "/api/auth/forgot-password";

  @Autowired MockMvc mockMvc;

  static Stream<Arguments> invalidEmails() {
    return Stream.of(REGISTER, LOGIN, FORGOT)
        .flatMap(
            url ->
                Stream.of(
                        "{\"email\":\"not-an-email\",\"password\":\"long-enough\"}",
                        "{\"email\":\"\",\"password\":\"long-enough\"}",
                        "{\"password\":\"long-enough\"}")
                    .map(body -> Arguments.of(url, body)));
  }

  static Stream<Arguments> invalidPasswords() {
    // %s is the password property: too short, empty, blank and absent.
    return Stream.of("\"short12\"", "\"\"", "\"        \"", "null")
        .flatMap(
            value ->
                Stream.of(
                    Arguments.of(
                        REGISTER, "{\"email\":\"a@x.io\",\"password\":" + value + "}", "password"),
                    Arguments.of(
                        LOGIN, "{\"email\":\"a@x.io\",\"password\":" + value + "}", "password"),
                    Arguments.of(
                        RESET,
                        "{\"token\":\"any-token\",\"newPassword\":" + value + "}",
                        "newPassword"),
                    Arguments.of(INVITATION, "{\"password\":" + value + "}", "password")));
  }

  @ParameterizedTest
  @MethodSource("invalidEmails")
  void invalidEmailIsRejected(String url, String body) throws Exception {
    send(url, body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(containsString("email: ")));

    assertThat(registeredUsers()).isZero();
  }

  @ParameterizedTest
  @MethodSource("invalidPasswords")
  void invalidPasswordIsRejected(String url, String body, String field) throws Exception {
    send(url, body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(containsString(field + ": ")));

    assertThat(registeredUsers()).isZero();
  }

  @Test
  void shortPasswordMessageStatesTheMinimumLength() throws Exception {
    send(REGISTER, "{\"email\":\"a@x.io\",\"password\":\"short12\"}")
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.message").value("password: Password must be at least 8 characters long"));
  }

  @Test
  void passwordOfTheMinimumLengthIsAccepted() throws Exception {
    send(REGISTER, "{\"email\":\"a@x.io\",\"password\":\"exactly8\"}").andExpect(status().isOk());

    assertThat(registeredUsers()).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"not-an-email", ""})
  void invitationToAnInvalidEmailIsRejected(String email) throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");

    mockMvc
        .perform(post("/api/invitations/send").param("email", email).with(user(admin)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(containsString("email: ")));

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM public.invitation_token", Integer.class))
        .isZero();
  }

  @Test
  void emptyPasswordIsReportedOnce() throws Exception {
    send(REGISTER, "{\"email\":\"a@x.io\",\"password\":\"\"}")
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.message").value("password: Password must be at least 8 characters long"));
  }

  private ResultActions send(String url, String body) throws Exception {
    return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private int registeredUsers() {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM public.users", Integer.class);
  }
}
