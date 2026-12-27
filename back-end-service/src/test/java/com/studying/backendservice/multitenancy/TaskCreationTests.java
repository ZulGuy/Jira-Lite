package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.ProjectRole;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Who may create a task in a project, and whom the new task names as its initiator. */
@AutoConfigureMockMvc
class TaskCreationTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;
  @MockitoBean JavaMailSender mailSender;

  private User colleague;
  private User editor;
  private int projectId;

  @BeforeEach
  void seedData() {
    colleague = createMember("colleague@a.io");
    editor = createMember("editor@a.io");
    projectId = createProject(TENANT_A, "alpha");
    addToProject(TENANT_A, projectId, editor, ProjectRole.EDITOR);
    when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
  }

  @Test
  void initiatorDefaultsToTheCurrentUser() throws Exception {
    createTaskAs(editor, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.initiatorId").value(editor.getId()));

    assertThat(storedInitiatorId()).isEqualTo(editor.getId());
  }

  @Test
  void editorMayNameAnotherUserAsInitiator() throws Exception {
    createTaskAs(editor, colleague.getId())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.initiatorId").value(colleague.getId()));

    assertThat(storedInitiatorId()).isEqualTo(colleague.getId());
  }

  private ResultActions createTaskAs(User caller, Integer initiatorId) throws Exception {
    String initiator = initiatorId == null ? "" : ",\"initiatorId\":" + initiatorId;
    String token = jwtService.generateToken(Map.of("tenantId", TENANT_A), caller);
    return mockMvc.perform(
        post("/api/tasks")
            .cookie(new Cookie("jwt", token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"summary":"s","description":"d","projectId":%d%s}"""
                    .formatted(projectId, initiator)));
  }

  private int storedInitiatorId() {
    return jdbcTemplate.queryForObject("SELECT initiator_id FROM tenant_a.tasks", Integer.class);
  }
}
