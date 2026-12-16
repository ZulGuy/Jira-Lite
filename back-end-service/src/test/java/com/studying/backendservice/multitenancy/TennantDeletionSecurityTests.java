package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.Role;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** A tenant can be deleted only by an administrator of that same tenant. */
@AutoConfigureMockMvc
class TennantDeletionSecurityTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;

  @Test
  void adminOfAnotherTenantCannotDeleteIt() throws Exception {
    User adminOfA = createUser(TENANT_A, "admin@a.io");

    mockMvc
        .perform(
            delete("/api/tennants/{id}", tennantId(TENANT_B)).cookie(jwtCookie(adminOfA, TENANT_A)))
        .andExpect(status().isForbidden());

    assertThat(schemaExists(TENANT_B)).isTrue();
  }

  @Test
  void regularUserCannotDeleteTheirTenant() throws Exception {
    User user = saveUser(TENANT_A, "user@a.io", TENANT_A, Role.ROLE_USER);

    mockMvc
        .perform(
            delete("/api/tennants/{id}", tennantId(TENANT_A)).cookie(jwtCookie(user, TENANT_A)))
        .andExpect(status().isForbidden());

    assertThat(schemaExists(TENANT_A)).isTrue();
  }

  @Test
  void adminCanDeleteTheirOwnTenant() throws Exception {
    User adminOfA = createUser(TENANT_A, "admin@a.io");

    mockMvc
        .perform(
            delete("/api/tennants/{id}", tennantId(TENANT_A)).cookie(jwtCookie(adminOfA, TENANT_A)))
        .andExpect(status().isOk());

    assertThat(schemaExists(TENANT_A)).isFalse();
    assertThat(schemaExists(TENANT_B)).isTrue();
  }

  @Test
  void tenantThatSentInvitationsCanBeDeleted() throws Exception {
    User adminOfA = createUser(TENANT_A, "admin@a.io");
    jdbcTemplate.update(
        "INSERT INTO public.invitation_token (email, token, tennant, expires_at)"
            + " VALUES ('invited@a.io', 'invite-token', ?, NOW() + INTERVAL '1 day')",
        TENANT_A);

    mockMvc
        .perform(
            delete("/api/tennants/{id}", tennantId(TENANT_A)).cookie(jwtCookie(adminOfA, TENANT_A)))
        .andExpect(status().isOk());

    assertThat(schemaExists(TENANT_A)).isFalse();
  }

  private int tennantId(String name) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM public.tennants WHERE name = ?", Integer.class, name);
  }

  private boolean schemaExists(String schema) {
    return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = ?",
            Integer.class,
            schema)
        == 1;
  }

  private Cookie jwtCookie(User user, String tenant) {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", tenant), user));
  }
}
