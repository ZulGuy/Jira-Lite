package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.Role;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Accounts must stay inside their tenant and their passwords must never leave the server. */
@AutoConfigureMockMvc
class UserAccountSecurityTests extends AbstractTenantIntegrationTest {

  private static final String NEW_TENANT = "newco";

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;

  @AfterEach
  void dropCreatedTenant() {
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + NEW_TENANT + " CASCADE");
  }

  @Test
  void tenantAdminCannotMoveAUserToAnotherTenant() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");

    mockMvc
        .perform(
            put("/api/users/{id}", admin.getId())
                .cookie(jwtCookie(admin, TENANT_A))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody(admin.getId(), "admin@a.io", TENANT_B)))
        .andExpect(status().isOk());

    assertThat(column(TENANT_A, "tenant_name", admin.getId())).isEqualTo(TENANT_A);
  }

  @Test
  void updateChangesTheUserFromThePathNotFromTheBody() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    User first = createUser(TENANT_A, "first@a.io");
    User second = createUser(TENANT_A, "second@a.io");

    mockMvc
        .perform(
            put("/api/users/{id}", first.getId())
                .cookie(jwtCookie(admin, TENANT_A))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody(second.getId(), "second@a.io", TENANT_A, Role.ROLE_USER)))
        .andExpect(status().isOk());

    assertThat(column(TENANT_A, "role", first.getId())).isEqualTo("ROLE_USER");
    assertThat(column(TENANT_A, "role", second.getId())).isEqualTo("ROLE_ADMIN");
  }

  @Test
  void updateCannotRenameAnAccountAndLockItOut() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    User user = createUser(TENANT_A, "first@a.io");
    createRegistryUser("first@a.io", TENANT_A);

    mockMvc
        .perform(
            put("/api/users/{id}", user.getId())
                .cookie(jwtCookie(admin, TENANT_A))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody(user.getId(), "renamed@a.io", TENANT_A)))
        .andExpect(status().isOk());

    login("first@a.io", "password");
  }

  @Test
  void regularUserCannotDeleteUsers() throws Exception {
    User user = saveUser(TENANT_A, "user@a.io", TENANT_A, Role.ROLE_USER);
    User victim = saveUser(TENANT_A, "victim@a.io", TENANT_A, Role.ROLE_USER);

    mockMvc
        .perform(delete("/api/users/{id}", victim.getId()).cookie(jwtCookie(user, TENANT_A)))
        .andExpect(status().isForbidden());

    assertThat(userCount(victim.getId())).isEqualTo(1);
  }

  @Test
  void adminCanDeleteRegularUsersButNotAdmins() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    User otherAdmin = createUser(TENANT_A, "other@a.io");
    User user = saveUser(TENANT_A, "user@a.io", TENANT_A, Role.ROLE_USER);

    mockMvc
        .perform(delete("/api/users/{id}", otherAdmin.getId()).cookie(jwtCookie(admin, TENANT_A)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(delete("/api/users/{id}", user.getId()).cookie(jwtCookie(admin, TENANT_A)))
        .andExpect(status().isOk());

    assertThat(userCount(otherAdmin.getId())).isEqualTo(1);
    assertThat(userCount(user.getId())).isZero();
  }

  private int userCount(int userId) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM tenant_a.users WHERE id = ?", Integer.class, userId);
  }

  @Test
  void regularUserCannotUpdateOtherUsers() throws Exception {
    User user = saveUser(TENANT_A, "user@a.io", TENANT_A, Role.ROLE_USER);
    User victim = createUser(TENANT_A, "victim@a.io");

    mockMvc
        .perform(
            put("/api/users/{id}", victim.getId())
                .cookie(jwtCookie(user, TENANT_A))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody(victim.getId(), "stolen@a.io", TENANT_A)))
        .andExpect(status().isForbidden());

    assertThat(column(TENANT_A, "username", victim.getId())).isEqualTo("victim@a.io");
  }

  @Test
  void loginUsesTheAccountWithTheExactEmail() throws Exception {
    createRegistryUser("xbob@x.io", TENANT_B);
    createRegistryUser("bob@x.io", TENANT_A);
    createUser(TENANT_A, "bob@x.io");

    login("bob@x.io", "password");
  }

  @Test
  void switchTenantUsesTheAccountWithTheExactEmail() throws Exception {
    createRegistryUser("xbob@x.io", TENANT_B);
    User bob = createRegistryUser("bob@x.io", TENANT_A);

    mockMvc
        .perform(get("/api/auth/switch-tenant").cookie(jwtCookie(bob, "public")))
        .andExpect(status().isOk())
        .andExpect(content().string("Tenant switched to " + TENANT_A));
  }

  @Test
  void registeredUserCanLogIn() throws Exception {
    register("new@x.io");

    login("new@x.io", "secret-password");
  }

  @Test
  void acceptedInvitationStoresAUsablePassword() throws Exception {
    // Covers password storage only: the endpoint is still closed to anonymous invitees, and login
    // works here because the name sent equals the invited email.
    User admin = createUser(TENANT_A, "admin@a.io");
    jdbcTemplate.update(
        "INSERT INTO public.invitation_token (email, token, tennant, expires_at)"
            + " VALUES ('invited@a.io', 'invite-token', ?, NOW() + INTERVAL '1 day')",
        TENANT_A);

    mockMvc
        .perform(
            post("/api/invitations/register")
                .param("token", "invite-token")
                .cookie(jwtCookie(admin, TENANT_A))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"invited@a.io","password":"secret-password"}"""))
        .andExpect(status().isOk());

    login("invited@a.io", "secret-password");
  }

  @Test
  void creatorOfATenantCanLogInToIt() throws Exception {
    register("founder@x.io");
    Cookie publicCookie = login("founder@x.io", "secret-password");

    mockMvc
        .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(publicCookie))
        .andExpect(status().isCreated());

    Cookie tenantCookie = login("founder@x.io", "secret-password");
    assertThat(jwtService.extractAllClaims(tenantCookie.getValue()).get("tennantId"))
        .isEqualTo(NEW_TENANT);
  }

  @Test
  void userResponsesNeverContainPasswords() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");

    for (String path :
        new String[] {"/api/users", "/api/users/" + admin.getId(), "/api/users/current"}) {
      mockMvc
          .perform(get(path).cookie(jwtCookie(admin, TENANT_A)))
          .andExpect(status().isOk())
          .andExpect(
              content()
                  .string(allOf(not(containsString("password")), not(containsString("$2a$")))));
    }
  }

  @Test
  void publicAccountCannotReadTheUserRegistry() throws Exception {
    User outsider = createRegistryUser("outsider@x.io", "public");
    User victim = createRegistryUser("victim@x.io", TENANT_B);
    Cookie cookie = jwtCookie(outsider, "public");

    mockMvc.perform(get("/api/users").cookie(cookie)).andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/users/{id}", victim.getId()).cookie(cookie))
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/api/users/current").cookie(cookie)).andExpect(status().isOk());
  }

  private void register(String email) throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, "secret-password")))
        .andExpect(status().isOk());
  }

  private Cookie login(String email, String password) throws Exception {
    return mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, password)))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getCookie("jwt");
  }

  private String credentials(String email, String password) {
    return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
  }

  private String updateBody(int id, String email, String tenant) {
    return updateBody(id, email, tenant, Role.ROLE_ADMIN);
  }

  private String updateBody(int id, String email, String tenant, Role role) {
    return """
        {"id":%d,"name":"%s","email":"%s","active":true,"role":"%s","tennant":"%s"}"""
        .formatted(id, email, email, role, tenant);
  }

  private String column(String schema, String column, int userId) {
    return jdbcTemplate.queryForObject(
        "SELECT " + column + " FROM " + schema + ".users WHERE id = ?", String.class, userId);
  }

  private Cookie jwtCookie(User user, String tenant) {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", tenant), user));
  }
}
