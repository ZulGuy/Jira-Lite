package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** A tenant member logs in against the tenant schema, so a reset must change the password there. */
@AutoConfigureMockMvc
class PasswordResetTenantTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;

  @Test
  void tenantMemberLogsInWithTheNewPasswordOnly() throws Exception {
    // The other account makes the member's id differ between public and the tenant schema.
    register("other@a.io");
    register("member@a.io");
    joinTenant("member@a.io");
    insertNamesakeInTenantB("member@a.io");

    resetPassword("member@a.io", "new-password");

    login("member@a.io", "new-password").andExpect(status().isOk());
    login("member@a.io", "old-password").andExpect(status().isUnauthorized());
    login("other@a.io", "old-password").andExpect(status().isOk());
    assertThat(namesakePasswordInTenantB()).isEqualTo("untouched");
  }

  @Test
  void publicUserLogsInWithTheNewPassword() throws Exception {
    register("solo@a.io");

    resetPassword("solo@a.io", "new-password");

    login("solo@a.io", "new-password").andExpect(status().isOk());
  }

  /** A row with the same email in another tenant, to prove it is left alone. */
  private void insertNamesakeInTenantB(String email) {
    jdbcTemplate.update(
        "INSERT INTO "
            + TENANT_B
            + ".users (email, username, password, role, tenant_name)"
            + " VALUES (?, ?, 'untouched', 'ROLE_USER', ?)",
        email,
        email,
        TENANT_B);
  }

  private String namesakePasswordInTenantB() {
    return jdbcTemplate.queryForObject("SELECT password FROM " + TENANT_B + ".users", String.class);
  }

  private void register(String email) throws Exception {
    json(
            "/api/auth/register",
            """
            {"email":"%s","password":"old-password"}""".formatted(email))
        .andExpect(status().isOk());
  }

  private void joinTenant(String email) throws Exception {
    jdbcTemplate.update(
        "INSERT INTO public.invitation_token (email, token, tenant, expires_at)"
            + " VALUES (?, 'invite-token', ?, NOW() + INTERVAL '1 day')",
        email,
        TENANT_A);
    json("/api/invitations/register?token=invite-token", "{\"password\":\"old-password\"}")
        .andExpect(status().isOk());
  }

  private void resetPassword(String email, String newPassword) throws Exception {
    json("/api/auth/forgot-password", "{\"email\":\"%s\"}".formatted(email))
        .andExpect(status().isOk());
    String token =
        jdbcTemplate.queryForObject("SELECT token FROM public.password_reset_tokens", String.class);
    json(
            "/api/auth/reset-password",
            """
            {"token":"%s","newPassword":"%s"}""".formatted(token, newPassword))
        .andExpect(status().isOk());
  }

  private ResultActions login(String email, String password) throws Exception {
    return json(
        "/api/auth/login",
        """
        {"email":"%s","password":"%s"}""".formatted(email, password));
  }

  private ResultActions json(String url, String body) throws Exception {
    return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
  }
}
