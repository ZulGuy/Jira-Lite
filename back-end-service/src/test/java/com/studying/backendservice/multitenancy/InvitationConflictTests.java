package com.studying.backendservice.multitenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** Sending an invitation that cannot succeed must answer with a readable error, not a 500. */
@AutoConfigureMockMvc
class InvitationConflictTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;

  @Test
  void invitingAnAlreadyRegisteredEmailReturnsConflict() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    createRegistryUser("taken@a.io", TENANT_A);

    mockMvc
        .perform(
            post("/api/invitations/send")
                .param("email", "taken@a.io")
                .cookie(jwtCookie(admin, TENANT_A)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("A user with this email is already registered."));
  }

  @Test
  void invitingTheSameEmailTwiceReturnsBadRequestWithMessage() throws Exception {
    User admin = createUser(TENANT_A, "admin@a.io");
    jdbcTemplate.update(
        "INSERT INTO public.invitation_token (email, token, tennant, expires_at)"
            + " VALUES ('pending@a.io', 'pending-token', ?, NOW() + INTERVAL '1 day')",
        TENANT_A);

    mockMvc
        .perform(
            post("/api/invitations/send")
                .param("email", "pending@a.io")
                .cookie(jwtCookie(admin, TENANT_A)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("An invitation has already been sent"));
  }

  private Cookie jwtCookie(User user, String tenant) {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", tenant), user));
  }
}
