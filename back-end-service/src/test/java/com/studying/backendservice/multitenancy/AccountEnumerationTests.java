package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Public endpoints must not reveal which accounts exist, and must not follow X-Tenant-Id. */
@AutoConfigureMockMvc
class AccountEnumerationTests extends AbstractTenantIntegrationTest {

  private static final String GENERIC_LOGIN_ERROR = "Invalid email or password";
  private static final String RESET_ANSWER = "If the account exists, a reset link has been sent.";

  @Autowired MockMvc mockMvc;
  @MockitoBean JavaMailSender mailSender;

  @BeforeEach
  void mailSenderBuildsMessages() {
    when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
  }

  @Test
  void loginWithUnknownEmailIsUnauthorizedWithAGenericMessage() throws Exception {
    mockMvc
        .perform(login("nobody@x.io", "whatever"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.message").value(GENERIC_LOGIN_ERROR));
  }

  @Test
  void loginWithAWrongPasswordLooksTheSameAsAnUnknownEmail() throws Exception {
    register("known@x.io");

    mockMvc
        .perform(login("known@x.io", "wrong-password"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.message").value(GENERIC_LOGIN_ERROR));
  }

  @Test
  void forgotPasswordAnswersTheSameForKnownAndUnknownEmails() throws Exception {
    register("known@x.io");

    String known =
        mockMvc
            .perform(forgotPassword("known@x.io", null))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    awaitResetMail();
    String unknown =
        mockMvc
            .perform(forgotPassword("nobody@x.io", null))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(known).isEqualTo(unknown).contains(RESET_ANSWER);
  }

  @Test
  void forgotPasswordIgnoresTheTenantHeader() throws Exception {
    register("known@x.io");

    mockMvc
        .perform(forgotPassword("known@x.io", TENANT_A))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value(RESET_ANSWER));

    awaitResetMail();
    Integer tokens =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM public.password_reset_tokens", Integer.class);
    assertThat(tokens).isEqualTo(1);
  }

  @Test
  void resetPasswordIgnoresTheTenantHeader() throws Exception {
    register("known@x.io");
    mockMvc.perform(forgotPassword("known@x.io", null)).andExpect(status().isOk());
    awaitResetMail();
    String token =
        jdbcTemplate.queryForObject("SELECT token FROM public.password_reset_tokens", String.class);

    mockMvc
        .perform(
            post("/api/auth/reset-password")
                .header("X-Tenant-Id", TENANT_A)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"new-password\"}"))
        .andExpect(status().isOk());

    mockMvc.perform(login("known@x.io", "new-password")).andExpect(status().isOk());
  }

  // The mail is sent asynchronously; wait for it so it cannot leak into a later test's mock.
  private void awaitResetMail() {
    verify(mailSender, timeout(5000)).send(any(MimeMessage.class));
  }

  @Test
  void loginToADisabledAccountLooksTheSameAsAWrongPassword() throws Exception {
    register("known@x.io");
    jdbcTemplate.update("UPDATE public.users SET active = false WHERE email = 'known@x.io'");

    mockMvc
        .perform(login("known@x.io", "secret-password"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.message").value(GENERIC_LOGIN_ERROR));
  }

  @Test
  void resetPasswordWithAnUnknownTokenIsABadRequestEvenWithATenantHeader() throws Exception {
    mockMvc
        .perform(
            post("/api/auth/reset-password")
                .header("X-Tenant-Id", TENANT_A)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"no-such-token\",\"newPassword\":\"new-password\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid token"));
  }

  private void register(String email) throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"secret-password\"}".formatted(email)))
        .andExpect(status().isOk());
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder login(
      String email, String password) {
    return post("/api/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder forgotPassword(
      String email, String tenantHeader) {
    var request =
        post("/api/auth/forgot-password")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\"}".formatted(email));
    return tenantHeader == null ? request : request.header("X-Tenant-Id", tenantHeader);
  }
}
