package com.studying.backendservice.multitenancy;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.ProjectDTO;
import com.studying.backendservice.dto.TaskDTO;
import com.studying.backendservice.entities.tenantentities.ProjectUser;
import com.studying.backendservice.entities.userentity.PasswordHash;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.repositories.tenantrepos.ProjectRepository;
import com.studying.backendservice.repositories.tenantrepos.ProjectUserRepository;
import com.studying.backendservice.repositories.tenantrepos.UserRepository;
import com.studying.backendservice.services.ProjectService;
import com.studying.backendservice.services.SchemaService;
import com.studying.backendservice.services.TaskService;
import com.studying.backendservice.services.implementation.TenantServiceImpl;
import com.studying.backendservice.utils.ProjectRole;
import com.studying.backendservice.utils.Role;
import com.studying.backendservice.utils.Status;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Full application context with two real tenant schemas built from tenant-template.sql. */
@SpringBootTest
abstract class AbstractTenantIntegrationTest {

  static final String TENANT_A = "tenant_a";
  static final String TENANT_B = "tenant_b";

  @Autowired JdbcTemplate jdbcTemplate;
  @Autowired TenantServiceImpl tenantService;
  @Autowired ProjectService projectService;
  @Autowired TaskService taskService;
  @Autowired ProjectRepository projectRepository;
  @Autowired ProjectUserRepository projectUserRepository;
  @Autowired UserRepository userRepository;
  @Autowired PasswordEncoder passwordEncoder;
  @Autowired SchemaService schemaService;

  @DynamicPropertySource
  static void configureProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.public.url", SharedPostgres.INSTANCE::getJdbcUrl);
    registry.add("spring.datasource.public.username", SharedPostgres.INSTANCE::getUsername);
    registry.add("spring.datasource.public.password", SharedPostgres.INSTANCE::getPassword);
    registry.add("spring.datasource.tenant.url", SharedPostgres.INSTANCE::getJdbcUrl);
    registry.add("spring.datasource.tenant.username", SharedPostgres.INSTANCE::getUsername);
    registry.add("spring.datasource.tenant.password", SharedPostgres.INSTANCE::getPassword);
    registry.add("spring.liquibase.enabled", () -> "true");
    registry.add("jwt.secret", () -> "test-jwt-secret-for-integration-tests");
    registry.add("spring.mail.username", () -> "test@example.com");
    registry.add("spring.mail.password", () -> "unused");
    registry.add("frontend.url", () -> "https://jira.example.com");
  }

  @BeforeEach
  void prepareTenants() {
    jdbcTemplate.execute("DELETE FROM public.password_reset_tokens");
    jdbcTemplate.execute("DELETE FROM public.invitation_token");
    jdbcTemplate.execute("DELETE FROM public.tenants WHERE name <> 'public'");
    jdbcTemplate.execute("DELETE FROM public.users");
    jdbcTemplate.execute("ALTER SEQUENCE public.users_id_seq RESTART WITH 1");
    for (String tenant : new String[] {TENANT_A, TENANT_B}) {
      tenantService.createSchema(tenant);
      // RESTART IDENTITY makes ids collide between tenants, as they do in production.
      jdbcTemplate.execute(
          "TRUNCATE " + tenant + ".users, " + tenant + ".projects" + " RESTART IDENTITY CASCADE");
      jdbcTemplate.update("INSERT INTO public.tenants (name, status) VALUES (?, TRUE)", tenant);
    }
    schemaService.invalidate();
  }

  @AfterEach
  void clearTenantContext() {
    TenantContext.clear();
  }

  <T> T inTenant(String tenant, Supplier<T> action) {
    TenantContext.setTenantId(tenant);
    try {
      return action.get();
    } finally {
      TenantContext.clear();
    }
  }

  void runInTenant(String tenant, Runnable action) {
    inTenant(
        tenant,
        () -> {
          action.run();
          return null;
        });
  }

  User createUser(String tenant, String email) {
    return saveUser(tenant, email, tenant, Role.ROLE_ADMIN);
  }

  /** A row of the public registry, which tells login and switch-tenant where a user lives. */
  User createRegistryUser(String email, String homeTenant) {
    return saveUser("public", email, homeTenant, Role.ROLE_USER);
  }

  User saveUser(String schema, String email, String tenantName, Role role) {
    return inTenant(
        schema,
        () -> {
          User user =
              new User(
                  email, PasswordHash.encode("password", passwordEncoder), email, tenantName, role);
          user.setEnabled(true);
          return userRepository.save(user);
        });
  }

  User createMember(String email) {
    return saveUser(TENANT_A, email, TENANT_A, Role.ROLE_USER);
  }

  void addToProject(String tenant, int projectId, User user, ProjectRole role) {
    runInTenant(
        tenant,
        () ->
            projectUserRepository.save(
                new ProjectUser(
                    projectRepository.findById(projectId).orElseThrow(), user, Set.of(role))));
  }

  int createProject(String tenant, String name) {
    return inTenant(
        tenant,
        () -> {
          ProjectDTO project = new ProjectDTO();
          project.setName(name);
          project.setDescription(name + " description");
          projectService.addProject(project);
          return jdbcTemplate.queryForObject(
              "SELECT id FROM " + tenant + ".projects WHERE name = ?", Integer.class, name);
        });
  }

  int createTask(String tenant, int projectId, User initiator, String summary) {
    return inTenant(
        tenant,
        () -> {
          TaskDTO task = new TaskDTO();
          task.setSummary(summary);
          task.setDescription(summary + " description");
          task.setProjectId(projectId);
          task.setInitiatorId(initiator.getId());
          task.setStatus(Status.TODO);
          return taskService.createTask(task).getId();
        });
  }
}
