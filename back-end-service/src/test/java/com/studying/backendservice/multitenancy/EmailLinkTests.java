package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Links in emails must point to the configured frontend address, not to a developer machine. */
@AutoConfigureMockMvc
class EmailLinkTests extends AbstractTenantIntegrationTest {

  // Set as frontend.url by the base class.
  private static final String FRONTEND_URL = "https://jira.example.com";

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;
  @MockitoBean JavaMailSender mailSender;

  @BeforeEach
  void stubMailSender() {
    when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
  }

  @Test
  void passwordResetLinkPointsToTheFrontend() throws Exception {
    createRegistryUser("user@a.io", TENANT_A);

    mockMvc
        .perform(
            post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"email":"user@a.io"}"""))
        .andExpect(status().isOk());

    String body = bodyOfSentMail();
    String token =
        jdbcTemplate.queryForObject("SELECT token FROM public.password_reset_tokens", String.class);
    assertThat(body).contains(FRONTEND_URL + "/reset-password?token=" + token);
  }

  @Test
  void invitationLinkPointsToTheFrontend() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");

    mockMvc
        .perform(post("/api/invitations/send").param("email", "new@a.io").cookie(jwtCookie(admin)))
        .andExpect(status().isOk());

    String body = bodyOfSentMail();
    String token =
        jdbcTemplate.queryForObject("SELECT token FROM public.invitation_token", String.class);
    assertThat(body).contains(FRONTEND_URL + "/register-invite?token=" + token);
  }

  @Test
  void newTaskLinkPointsToTheFrontend() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    int projectId = createProject(TENANT_A, "alpha");

    mockMvc
        .perform(
            post("/api/tasks")
                .cookie(jwtCookie(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"summary":"s","description":"d","projectId":%d,"initiatorId":%d,"status":"TODO"}"""
                        .formatted(projectId, admin.getId())))
        .andExpect(status().isOk());

    String body = bodyOfSentMail();
    int taskId = jdbcTemplate.queryForObject("SELECT id FROM tenant_a.tasks", Integer.class);
    assertThat(body).contains(FRONTEND_URL + "/task/" + taskId);
  }

  @Test
  void newCommentLinkPointsToTheFrontend() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    int taskId = createTask(TENANT_A, createProject(TENANT_A, "alpha"), admin, "task");

    mockMvc
        .perform(
            post("/api/comments/tasks/{taskId}", taskId)
                .cookie(jwtCookie(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"description":"hello"}"""))
        .andExpect(status().isOk());

    assertThat(bodyOfSentMail()).contains(FRONTEND_URL + "/task/" + taskId);
  }

  private String bodyOfSentMail() throws Exception {
    ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
    // Some mails are sent from another thread.
    verify(mailSender, timeout(5000)).send(message.capture());
    return textOf(message.getValue());
  }

  private static String textOf(Part part) throws MessagingException, IOException {
    Object content = part.getContent();
    if (!(content instanceof Multipart multipart)) {
      return content.toString();
    }
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < multipart.getCount(); i++) {
      text.append(textOf(multipart.getBodyPart(i)));
    }
    return text.toString();
  }

  private Cookie jwtCookie(User user) {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", TENANT_A), user));
  }
}
