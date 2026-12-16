package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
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

/**
 * Notifications are sent from another thread, where no tenant is set. The registry holds a stranger
 * with the same id as the tenant user, so a lookup made on that thread picks the wrong address.
 */
@AutoConfigureMockMvc
class NotificationRecipientTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;
  @MockitoBean JavaMailSender mailSender;

  private User alice;
  private int projectId;

  @BeforeEach
  void seedData() {
    User stranger = createRegistryUser("stranger@b.io", TENANT_B);
    alice = createUser(TENANT_A, "alice@a.io");
    assertThat(alice.getId()).isEqualTo(stranger.getId());
    projectId = createProject(TENANT_A, "alpha");
    when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
  }

  @Test
  void newTaskNotificationGoesToTheInitiator() throws Exception {
    mockMvc
        .perform(
            post("/api/tasks")
                .cookie(aliceCookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"summary":"s","description":"d","projectId":%d,"initiatorId":%d,"status":"TODO"}"""
                        .formatted(projectId, alice.getId())))
        .andExpect(status().isOk());

    assertThat(recipientOfSentMail()).isEqualTo("alice@a.io");
  }

  @Test
  void newCommentNotificationGoesToTheInitiator() throws Exception {
    int taskId = createTask(TENANT_A, projectId, alice, "task");

    addComment(taskId);

    assertThat(recipientOfSentMail()).isEqualTo("alice@a.io");
  }

  @Test
  void commentOnATaskWithoutInitiatorIsSavedAndSendsNothing() throws Exception {
    int taskId = createTask(TENANT_A, projectId, alice, "task");
    jdbcTemplate.update("UPDATE tenant_a.tasks SET initiator_id = NULL WHERE id = ?", taskId);

    addComment(taskId);

    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tenant_a.comments", Integer.class))
        .isEqualTo(1);
    verify(mailSender, after(1000).never()).send(any(MimeMessage.class));
  }

  private void addComment(int taskId) throws Exception {
    mockMvc
        .perform(
            post("/api/comments/tasks/{taskId}", taskId)
                .cookie(aliceCookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"description":"hello"}"""))
        .andExpect(status().isOk());
  }

  private String recipientOfSentMail() throws Exception {
    ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
    verify(mailSender, timeout(5000)).send(message.capture());
    return message.getValue().getRecipients(RecipientType.TO)[0].toString();
  }

  private Cookie aliceCookie() {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", TENANT_A), alice));
  }
}
