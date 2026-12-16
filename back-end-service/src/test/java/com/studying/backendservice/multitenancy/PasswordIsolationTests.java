package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.services.implementation.SecurityService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** A password hash is never handed out, the principal drops it, and secrets stay out of logs. */
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class PasswordIsolationTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;
  @Autowired AuthenticationManager authenticationManager;
  @MockitoBean JavaMailSender mailSender;
  @MockitoSpyBean SecurityService securityService;

  @Test
  void userLoadedByOrdinaryCodeHandsOutNoPassword() {
    createUser(TENANT_A, "alice@a.io");

    User loaded =
        inTenant(TENANT_A, () -> userRepository.findByUsername("alice@a.io").orElseThrow());

    assertThat(loaded.getPassword()).isNull();
  }

  @Test
  void principalCannotCheckPasswordsAfterLogin() {
    createUser(TENANT_A, "alice@a.io");

    Object principal =
        inTenant(
            TENANT_A,
            () ->
                authenticationManager
                    .authenticate(new UsernamePasswordAuthenticationToken("alice@a.io", "password"))
                    .getPrincipal());

    assertThat(((User) principal).matchesPassword("password")).isFalse();
  }

  @Test
  void principalCannotCheckPasswordsDuringAuthenticatedRequests() throws Exception {
    User alice = createUser(TENANT_A, "alice@a.io");

    mockMvc
        .perform(
            get("/api/tennants")
                .cookie(
                    new Cookie(
                        "jwt", jwtService.generateToken(Map.of("tennantId", TENANT_A), alice))))
        .andExpect(status().isOk());

    ArgumentCaptor<User> principal = ArgumentCaptor.forClass(User.class);
    verify(securityService).haveAdminAccess(principal.capture());
    assertThat(principal.getValue().matchesPassword("password")).isFalse();
  }

  @Test
  void databaseErrorDoesNotPutTheHashInTheLog(CapturedOutput output) throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");

    // No role: the update violates a NOT NULL constraint, and PostgreSQL describes the whole row.
    mockMvc
        .perform(
            put("/api/users/{id}", admin.getId())
                .cookie(
                    new Cookie(
                        "jwt", jwtService.generateToken(Map.of("tennantId", TENANT_A), admin)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"id":1,"name":"admin@a.io","email":"admin@a.io","active":true}"""))
        .andExpect(status().is5xxServerError());

    assertThat(output.getAll()).contains("violates not-null constraint").doesNotContain("$2a$");
  }

  @Test
  void passwordCanBeResetAndTheTokenIsNotLogged(CapturedOutput output) throws Exception {
    createRegistryUser("carol@x.io", "public");
    when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));

    mockMvc
        .perform(
            post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"email":"carol@x.io"}"""))
        .andExpect(status().isOk());
    String token =
        jdbcTemplate.queryForObject("SELECT token FROM public.password_reset_tokens", String.class);
    mockMvc
        .perform(
            post("/api/auth/reset-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"new-password\"}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"email":"carol@x.io","password":"new-password"}"""))
        .andExpect(status().isOk());
    assertThat(output.getAll()).doesNotContain(token);
  }
}
