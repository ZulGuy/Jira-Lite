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
import org.springframework.test.web.servlet.ResultActions;

/** Invitees are not logged in, whether or not they already have an account. */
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
                .content("""
                {"password":"secret-password"}"""))
        .andExpect(status().isOk());

    assertThat(count(TENANT_A + ".users")).isEqualTo(1);
    assertThat(count(TENANT_B + ".users")).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM public.users WHERE email = 'invited@a.io'", String.class))
        .isEqualTo(TENANT_A);
  }

  @Test
  void existingAccountJoinsTheTenantWithItsOwnPassword() throws Exception {
    registerWithoutInvitation("own-password");
    String hashBefore = publicColumn("password");

    accept("own-password").andExpect(status().isOk());

    assertThat(publicColumn("tenant_name")).isEqualTo(TENANT_A);
    assertThat(publicColumn("password")).isEqualTo(hashBefore);
    assertThat(count("public.users")).isEqualTo(1);
    assertThat(count(TENANT_A + ".users")).isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM " + TENANT_A + ".users", String.class))
        .isEqualTo(TENANT_A);
    mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"email":"invited@a.io","password":"own-password"}"""))
        .andExpect(status().isOk());
  }

  @Test
  void existingAccountIsNotMovedWithAWrongPassword() throws Exception {
    registerWithoutInvitation("own-password");

    accept("wrong-password")
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Wrong password for the existing account"));

    assertThat(publicColumn("tenant_name")).isEqualTo("public");
    assertThat(count(TENANT_A + ".users")).isZero();
    assertThat(
            jdbcTemplate.queryForObject("SELECT used FROM public.invitation_token", Boolean.class))
        .isFalse();
  }

  @Test
  void accountOfAnotherTenantIsNotMoved() throws Exception {
    // The account joined a different tenant after the invitation was sent.
    registerWithoutInvitation("own-password");
    jdbcTemplate.update(
        "UPDATE public.users SET tenant_name = ? WHERE email = 'invited@a.io'", TENANT_B);

    accept("own-password")
        .andExpect(status().isBadRequest())
        .andExpect(content().string("A user with this email is already registered"));

    assertThat(publicColumn("tenant_name")).isEqualTo(TENANT_B);
    assertThat(count("public.users")).isEqualTo(1);
    assertThat(count(TENANT_A + ".users")).isZero();
    assertThat(
            jdbcTemplate.queryForObject("SELECT used FROM public.invitation_token", Boolean.class))
        .isFalse();
  }

  @Test
  void anonymousRegistrationWithAnUnknownTokenCreatesNoUser() throws Exception {
    mockMvc
        .perform(
            post("/api/invitations/register")
                .param("token", "no-such-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"password":"secret-password"}"""))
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

  private void registerWithoutInvitation(String password) throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"email":"invited@a.io","password":"%s"}"""
                        .formatted(password)))
        .andExpect(status().isOk());
  }

  private ResultActions accept(String password) throws Exception {
    return mockMvc.perform(
        post("/api/invitations/register")
            .param("token", "invite-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"password":"%s"}""".formatted(password)));
  }

  private String publicColumn(String column) {
    return jdbcTemplate.queryForObject(
        "SELECT " + column + " FROM public.users WHERE email = 'invited@a.io'", String.class);
  }

  private int count(String table) {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }
}
