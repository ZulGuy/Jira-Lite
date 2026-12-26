package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** An invited person has no account yet, so the invitation endpoints must work without a login. */
@AutoConfigureMockMvc
class InvitationAccessTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;

  @BeforeEach
  void invite() {
    jdbcTemplate.update(
        "INSERT INTO public.invitation_token (email, token, tenant, expires_at)"
            + " VALUES ('invited@a.io', 'invite-token', ?, NOW() + INTERVAL '1 day')",
        TENANT_A);
  }

  @Test
  void anonymousInviteeCanValidateTheToken() throws Exception {
    mockMvc
        .perform(get("/api/invitations/validate").param("token", "invite-token"))
        .andExpect(status().isOk())
        .andExpect(content().string("true"));
  }

  @Test
  void anonymousInviteeJoinsOnlyTheInvitingTenant() throws Exception {
    mockMvc
        .perform(
            post("/api/invitations/register")
                .param("token", "invite-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"invited@a.io","password":"secret-password"}"""))
        .andExpect(status().isOk());

    assertThat(count(TENANT_A + ".users")).isEqualTo(1);
    assertThat(count(TENANT_B + ".users")).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM public.users WHERE email = 'invited@a.io'", String.class))
        .isEqualTo(TENANT_A);
  }

  @Test
  void anonymousRegistrationWithAnUnknownTokenCreatesNoUser() throws Exception {
    mockMvc
        .perform(
            post("/api/invitations/register")
                .param("token", "no-such-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"name":"x@a.io","password":"secret-password"}"""))
        .andExpect(status().isBadRequest());

    assertThat(count("public.users")).isZero();
    assertThat(count(TENANT_A + ".users")).isZero();
  }

  @Test
  void anonymousVisitorCannotSendInvitations() throws Exception {
    mockMvc
        .perform(post("/api/invitations/send").param("email", "x@a.io"))
        .andExpect(status().isForbidden());
  }

  private int count(String table) {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }
}
