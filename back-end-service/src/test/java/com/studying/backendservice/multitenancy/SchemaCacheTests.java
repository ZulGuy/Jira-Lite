package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.utils.TennantCreationUtil;
import com.studying.backendservice.utils.TennantUtils;
import jakarta.servlet.http.Cookie;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** The tenant allowlist is cached; creating and deleting tenants must be reflected at once. */
@AutoConfigureMockMvc
class SchemaCacheTests extends AbstractTenantIntegrationTest {

  private static final String TENANT_C = "tenant_c";

  @Autowired TennantUtils tennantUtils;
  @Autowired MockMvc mockMvc;
  @MockitoSpyBean TennantCreationUtil tennantCreationUtil;

  @AfterEach
  void cleanUp() {
    TenantContext.clear();
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + TENANT_C + " CASCADE");
    schemaService.invalidate();
  }

  @Test
  void knownTenantIsAcceptedAndUnknownOneFallsBackToPublic() {
    tennantUtils.setTenant(TENANT_A);
    assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_A);

    tennantUtils.setTenant("no_such_tenant");
    assertThat(TenantContext.getTenantId()).isEqualTo("public");
  }

  @Test
  void systemSchemasAreNeverAccepted() {
    for (String schema : new String[] {"pg_catalog", "information_schema", "pg_toast"}) {
      tennantUtils.setTenant(schema);

      assertThat(TenantContext.getTenantId()).as(schema).isEqualTo("public");
    }
  }

  @Test
  void schemaListIsServedFromTheCacheUntilItIsInvalidated() {
    schemaService.getSchemas();

    // Created behind the application's back, so nothing invalidates the cache.
    jdbcTemplate.execute("CREATE SCHEMA " + TENANT_C);
    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo("public");

    schemaService.invalidate();
    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_C);
  }

  @Test
  void deletedTenantIsRejectedImmediately() {
    tennantService.createSchema(TENANT_C);
    jdbcTemplate.update("INSERT INTO public.tennants (name, status) VALUES (?, TRUE)", TENANT_C);
    schemaService.invalidate();
    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_C);
    Integer id =
        jdbcTemplate.queryForObject(
            "SELECT id FROM public.tennants WHERE name = ?", Integer.class, TENANT_C);

    tennantService.deleteTennant(id);

    // No TTL wait and no manual invalidate: the commit of deleteTennant has to clear the cache.
    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo("public");
    // The other tenants are unaffected.
    tennantUtils.setTenant(TENANT_A);
    assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_A);
  }

  @Test
  void createdTenantIsAcceptedImmediately() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    schemaService.getSchemas();

    mockMvc
        .perform(post("/api/tennants").param("name", TENANT_C).cookie(founder))
        .andExpect(status().isCreated());

    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_C);
  }

  @Test
  void tenantThatFailedToCreateIsNotAcceptedEvenIfItWasCachedMeanwhile() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    AtomicBoolean cachedWhileHalfCreated = new AtomicBoolean();
    doAnswer(
            invocation -> {
              // A concurrent request loads the list while the half-created schema exists.
              cachedWhileHalfCreated.set(loadSchemasOnAnotherThread().contains(TENANT_C));
              throw new IllegalStateException("copy failed");
            })
        .when(tennantCreationUtil)
        .copyUserToTenant(any());

    mockMvc
        .perform(post("/api/tennants").param("name", TENANT_C).cookie(founder))
        .andExpect(status().is5xxServerError());

    assertThat(cachedWhileHalfCreated).isTrue();
    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo("public");
    assertThat(schemaCount(TENANT_C)).isZero();
    assertThat(tenantRows(TENANT_C)).isZero();
  }

  @Test
  void failureToSaveTheRegistryRowCreatesNoSchemaAndLeavesNothingBehind() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    doAnswer(
            invocation -> {
              throw new IllegalStateException("registry write failed");
            })
        .when(tennantCreationUtil)
        .savePublicMetadata(anyString(), anyInt());

    mockMvc
        .perform(post("/api/tennants").param("name", TENANT_C).cookie(founder))
        .andExpect(status().is5xxServerError());

    // The registry row is written first, so a failure there happens before any schema exists.
    assertThat(schemaCount(TENANT_C)).isZero();
    assertThat(tenantRows(TENANT_C)).isZero();
    tennantUtils.setTenant(TENANT_C);
    assertThat(TenantContext.getTenantId()).isEqualTo("public");
  }

  @Test
  void creatingATenantWithAnExistingNameIsAConflictAndKeepsTheExistingTenant() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    jdbcTemplate.update(
        "INSERT INTO tenant_a.projects (name, description) VALUES ('keep-me', 'existing data')");

    int status =
        mockMvc
            .perform(post("/api/tennants").param("name", TENANT_A).cookie(founder))
            .andReturn()
            .getResponse()
            .getStatus();

    assertThat(schemaCount(TENANT_A)).isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM tenant_a.projects WHERE name = 'keep-me'", Integer.class))
        .isEqualTo(1);
    assertThat(status).isEqualTo(409);
  }

  // Another thread, because inside the request's transaction invalidate() is deferred to the
  // commit.
  private Set<String> loadSchemasOnAnotherThread() throws Exception {
    return CompletableFuture.supplyAsync(
            () -> {
              schemaService.invalidate();
              return schemaService.getSchemas();
            })
        .get(5, TimeUnit.SECONDS);
  }

  private Cookie registerAndLogin(String email) throws Exception {
    String body = "{\"email\":\"%s\",\"password\":\"secret-password\"}".formatted(email);
    mockMvc
        .perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isOk());
    return mockMvc
        .perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getCookie("jwt");
  }

  private int schemaCount(String name) {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM information_schema.schemata WHERE schema_name = ?",
        Integer.class,
        name);
  }

  private int tenantRows(String name) {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM public.tennants WHERE name = ?", Integer.class, name);
  }
}
