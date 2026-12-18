package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.SchemaService;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.Role;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The tenant allowlist comes from the database, so the filter must survive that being down. */
@AutoConfigureMockMvc
class TenantResolutionFailureTests extends AbstractTenantIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;
  @MockitoSpyBean SchemaService spiedSchemaService;

  @AfterEach
  void clearContext() {
    TenantContext.clear();
  }

  @Test
  void tenantHeaderWithTheSchemaListUnavailableIsServiceUnavailable() throws Exception {
    doThrow(new DataAccessResourceFailureException("db down"))
        .when(spiedSchemaService)
        .getSchemas();

    mockMvc
        .perform(get("/actuator/health").header("X-Tenant-Id", TENANT_A))
        .andExpect(status().isServiceUnavailable());
  }

  @Test
  void tokenWithTheSchemaListUnavailableIsServiceUnavailableAndNotAuthenticated() throws Exception {
    User user = new User("user@a.io", null, "user@a.io", TENANT_A, Role.ROLE_ADMIN);
    Cookie jwt = new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", TENANT_A), user));
    doThrow(new DataAccessResourceFailureException("db down"))
        .when(spiedSchemaService)
        .getSchemas();

    mockMvc.perform(get("/api/projects").cookie(jwt)).andExpect(status().isServiceUnavailable());
  }

  @Test
  void deleteTennantInvalidatesTheAllowlistInsideItsTransaction() {
    tennantService.createSchema("tenant_d");
    jdbcTemplate.update("INSERT INTO public.tennants (name, status) VALUES (?, TRUE)", "tenant_d");
    Integer id =
        jdbcTemplate.queryForObject(
            "SELECT id FROM public.tennants WHERE name = ?", Integer.class, "tenant_d");
    List<Boolean> insideTransaction = new ArrayList<>();
    doAnswer(
            invocation -> {
              insideTransaction.add(TransactionSynchronizationManager.isSynchronizationActive());
              return invocation.callRealMethod();
            })
        .when(spiedSchemaService)
        .invalidate();

    tennantService.deleteTennant(id);

    // Inside the transaction invalidate() waits for the commit instead of clearing the cache early.
    assertThat(insideTransaction).containsExactly(true);
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS tenant_d CASCADE");
  }
}
