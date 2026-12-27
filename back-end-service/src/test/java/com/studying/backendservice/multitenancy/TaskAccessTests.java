package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.ProjectRole;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** What an update does to the initiator of a task. */
@AutoConfigureMockMvc
class TaskAccessTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;

  private User author;
  private User viewer;
  private int firstTaskOfBeta;
  private int secondTaskOfAlpha;

  // Task ids and project ids deliberately do not line up: task 1 is in project 2, task 2 in
  // project 1.
  @BeforeEach
  void seedData() {
    author = createMember("author@a.io");
    viewer = createMember("viewer@a.io");
    int alpha = createProject(TENANT_A, "alpha");
    int beta = createProject(TENANT_A, "beta");
    firstTaskOfBeta = createTask(TENANT_A, beta, author, "beta task");
    secondTaskOfAlpha = createTask(TENANT_A, alpha, author, "alpha task");
    addToProject(TENANT_A, alpha, viewer, ProjectRole.VIEWER);
  }

  @Test
  void updateWithoutInitiatorKeepsIt() throws Exception {
    updateAsAdmin("");

    assertThat(initiatorOf(secondTaskOfAlpha)).isEqualTo(author.getId());
  }

  @Test
  void updateWithInitiatorChangesIt() throws Exception {
    updateAsAdmin(",\"initiatorId\":" + viewer.getId());

    assertThat(initiatorOf(secondTaskOfAlpha)).isEqualTo(viewer.getId());
  }

  private void updateAsAdmin(String initiator) throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    mockMvc
        .perform(
            put("/api/tasks/{id}", secondTaskOfAlpha)
                .cookie(cookieOf(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"summary":"s","description":"d","status":"DONE"%s}"""
                        .formatted(initiator)))
        .andExpect(status().isOk());
  }

  private int initiatorOf(int taskId) {
    return jdbcTemplate.queryForObject(
        "SELECT initiator_id FROM tenant_a.tasks WHERE id = ?", Integer.class, taskId);
  }

  private Cookie cookieOf(User user) {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tenantId", TENANT_A), user));
  }
}
