package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** If the registry write fails, accepting an invitation must leave no user in the tenant. */
@AutoConfigureMockMvc
class InvitationRollbackTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;

  @BeforeEach
  void invite() {
    jdbcTemplate.update(
        "INSERT INTO public.invitation_token (email, token, tenant, expires_at)"
            + " VALUES ('invited@a.io', 'invite-token', ?, NOW() + INTERVAL '1 day')",
        TENANT_A);
    insertNamesakeInTenantB("invited@a.io");
  }

  // The database container is shared between test classes.
  @AfterEach
  void allowRegistryWritesAgain() {
    jdbcTemplate.execute("DROP TRIGGER IF EXISTS reject_invited ON public.users");
    jdbcTemplate.execute("DROP FUNCTION IF EXISTS public.reject_invited()");
  }

  @Test
  void newInviteeLeavesNothingInTheTenantAndCanRetry() throws Exception {
    rejectRegistryWrites();

    assertThat(acceptSucceeds()).isFalse();

    assertNothingJoined();
    allowRegistryWritesAgain();
    assertThat(acceptSucceeds()).isTrue();
  }

  @Test
  void existingAccountLeavesNothingInTheTenantAndCanRetry() throws Exception {
    mockMvc.perform(
        post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"invited@a.io","password":"secret-password"}"""));
    rejectRegistryWrites();

    assertThat(acceptSucceeds()).isFalse();

    assertNothingJoined();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM public.users WHERE email = 'invited@a.io'", String.class))
        .isEqualTo("public");
    allowRegistryWritesAgain();
    assertThat(acceptSucceeds()).isTrue();
  }

  private void rejectRegistryWrites() {
    jdbcTemplate.execute(
        "CREATE FUNCTION public.reject_invited() RETURNS trigger LANGUAGE plpgsql AS"
            + " $$ BEGIN RAISE EXCEPTION 'registry unavailable'; END $$");
    jdbcTemplate.execute(
        "CREATE TRIGGER reject_invited BEFORE INSERT OR UPDATE ON public.users FOR EACH ROW"
            + " WHEN (NEW.email = 'invited@a.io') EXECUTE FUNCTION public.reject_invited()");
  }

  /** An unhandled server error reaches MockMvc as an exception, not as a status. */
  private boolean acceptSucceeds() {
    try {
      return mockMvc
              .perform(
                  post("/api/invitations/register")
                      .param("token", "invite-token")
                      .contentType(MediaType.APPLICATION_JSON)
                      .content("{\"password\":\"secret-password\"}"))
              .andReturn()
              .getResponse()
              .getStatus()
          == 200;
    } catch (Exception e) {
      return false;
    }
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

  private void assertNothingJoined() {
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + TENANT_A + ".users", Integer.class))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject("SELECT used FROM public.invitation_token", Boolean.class))
        .isFalse();
    assertThat(namesakePasswordInTenantB()).isEqualTo("untouched");
  }
}
