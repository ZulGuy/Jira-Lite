package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.studying.backendservice.dto.ProjectDTO;
import com.studying.backendservice.dto.TaskDTO;
import com.studying.backendservice.entities.userentity.User;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

class TenantRepositoryIsolationTests extends AbstractTenantIntegrationTest {

  @Autowired UserDetailsService userDetailsService;

  @Test
  void eachTenantListsOnlyItsOwnProjects() {
    createProject(TENANT_A, "alpha");
    createProject(TENANT_B, "bravo");

    assertThat(inTenant(TENANT_A, projectService::getAllProjectsForCurrentUser))
        .extracting(ProjectDTO::getName)
        .containsExactly("alpha");
    assertThat(inTenant(TENANT_B, projectService::getAllProjectsForCurrentUser))
        .extracting(ProjectDTO::getName)
        .containsExactly("bravo");
  }

  @Test
  void sameProjectIdResolvesToTheCurrentTenantsRecord() {
    int idInA = createProject(TENANT_A, "alpha");
    int idInB = createProject(TENANT_B, "bravo");
    assertThat(idInB).isEqualTo(idInA);

    assertThat(inTenant(TENANT_A, () -> projectService.getProjectById(idInA)).getName())
        .isEqualTo("alpha");
    assertThat(inTenant(TENANT_B, () -> projectService.getProjectById(idInB)).getName())
        .isEqualTo("bravo");
  }

  @Test
  void projectIdThatExistsOnlyInTenantAIsNotFoundInTenantB() {
    int idInA = createProject(TENANT_A, "alpha");

    assertThatThrownBy(() -> inTenant(TENANT_B, () -> projectService.getProjectById(idInA)))
        .isInstanceOf(EntityNotFoundException.class);
  }

  @Test
  void updateAndDeleteInTenantBDoNotTouchTenantA() {
    int idInA = createProject(TENANT_A, "alpha");
    int idInB = createProject(TENANT_B, "bravo");
    ProjectDTO rename = new ProjectDTO();
    rename.setName("renamed");
    rename.setDescription("renamed description");

    runInTenant(TENANT_B, () -> projectService.updateProject(idInB, rename));
    assertThat(inTenant(TENANT_A, () -> projectService.getProjectById(idInA)).getName())
        .isEqualTo("alpha");

    runInTenant(TENANT_B, () -> projectService.deleteProject(idInB));
    assertThat(inTenant(TENANT_A, projectService::getAllProjectsForCurrentUser))
        .extracting(ProjectDTO::getName)
        .containsExactly("alpha");
  }

  @Test
  void eachTenantListsOnlyItsOwnTasks() {
    User alice = createUser(TENANT_A, "alice@tenant_a");
    User bob = createUser(TENANT_B, "bob@tenant_b");
    int projectInA = createProject(TENANT_A, "alpha");
    int projectInB = createProject(TENANT_B, "bravo");
    createTask(TENANT_A, projectInA, alice, "task of A");
    createTask(TENANT_B, projectInB, bob, "task of B");

    assertThat(inTenant(TENANT_A, () -> taskService.getTasksForProject(projectInA)))
        .extracting(TaskDTO::getSummary)
        .containsExactly("task of A");
    assertThat(inTenant(TENANT_B, () -> taskService.getTasksForProject(projectInB)))
        .extracting(TaskDTO::getSummary)
        .containsExactly("task of B");
  }

  @Test
  void userOfTenantACannotBeLoadedInTenantB() {
    createUser(TENANT_A, "alice@tenant_a");

    assertThat(
            inTenant(TENANT_A, () -> userDetailsService.loadUserByUsername("alice@tenant_a"))
                .getUsername())
        .isEqualTo("alice@tenant_a");
    assertThatThrownBy(
            () -> inTenant(TENANT_B, () -> userDetailsService.loadUserByUsername("alice@tenant_a")))
        .isInstanceOf(UsernameNotFoundException.class);
  }
}
