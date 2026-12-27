package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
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

/** Text typed by users reaches notification emails as text, never as markup. */
@AutoConfigureMockMvc
class EmailEscapingTests extends AbstractTenantIntegrationTest {

  private static final String MARKUP = "<a href=\"https://evil.example\">click & win</a>";
  private static final String ESCAPED =
      "&lt;a href=&quot;https://evil.example&quot;&gt;click &amp; win&lt;/a&gt;";

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;
  @Autowired ObjectMapper objectMapper;
  @MockitoBean JavaMailSender mailSender;

  private User alice;
  private int projectId;

  @BeforeEach
  void seedData() {
    alice = createUser(TENANT_A, "alice@a.io");
    projectId = createProject(TENANT_A, "alpha");
    when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
  }

  @Test
  void taskSummaryIsEscaped() throws Exception {
    createTaskThroughApi(MARKUP, "plain");

    assertArrivesAsText(sentHtml());
  }

  @Test
  void taskDescriptionIsEscaped() throws Exception {
    createTaskThroughApi("plain", MARKUP);

    assertArrivesAsText(sentHtml());
  }

  @Test
  void commentTextIsEscaped() throws Exception {
    int taskId = createTask(TENANT_A, projectId, alice, "task");

    addComment(taskId, Map.of("description", MARKUP));

    assertArrivesAsText(sentHtml());
  }

  // The author is whoever is logged in; a name sent in the request must not reach the email.
  @Test
  void commentAuthorComesFromTheServer() throws Exception {
    int taskId = createTask(TENANT_A, projectId, alice, "task");

    addComment(taskId, Map.of("description", "hello", "authorName", MARKUP));

    assertThat(sentHtml()).doesNotContain("evil.example").contains("<b>alice@a.io</b> wrote:");
  }

  private void assertArrivesAsText(String html) {
    assertThat(html).contains(ESCAPED).doesNotContain("<a href=\"https://evil.example");
  }

  private void createTaskThroughApi(String summary, String description) throws Exception {
    perform(
        "/api/tasks",
        Map.of("summary", summary, "description", description, "projectId", projectId));
  }

  private void addComment(int taskId, Map<String, String> body) throws Exception {
    perform("/api/comments/tasks/" + taskId, body);
  }

  private void perform(String url, Object body) throws Exception {
    String token = jwtService.generateToken(Map.of("tenantId", TENANT_A), alice);
    mockMvc
        .perform(
            post(url)
                .cookie(new Cookie("jwt", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isOk());
  }

  private String sentHtml() throws Exception {
    ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
    verify(mailSender, timeout(5000)).send(message.capture());
    return textOf(message.getValue());
  }

  private static String textOf(Part part) throws Exception {
    if (part.getContent() instanceof Multipart multipart) {
      StringBuilder text = new StringBuilder();
      for (int i = 0; i < multipart.getCount(); i++) {
        text.append(textOf(multipart.getBodyPart(i)));
      }
      return text.toString();
    }
    return part.getContent().toString();
  }
}
