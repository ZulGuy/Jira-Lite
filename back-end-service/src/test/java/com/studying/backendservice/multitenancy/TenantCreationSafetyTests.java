package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.utils.TennantCreationUtil;
import jakarta.servlet.http.Cookie;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Creating a tenant must never touch a schema it does not own, and must clean up after itself. */
@AutoConfigureMockMvc
class TenantCreationSafetyTests extends AbstractTenantIntegrationTest {

  private static final String NEW_TENANT = "tenant_new";
  private static final String ORPHAN = "orphan_schema";

  @Autowired MockMvc mockMvc;
  @MockitoSpyBean TennantCreationUtil tennantCreationUtil;
  @MockitoSpyBean JdbcTemplate jdbcTemplateSpy;

  @AfterEach
  void cleanUp() {
    TenantContext.clear();
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + NEW_TENANT + " CASCADE");
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + ORPHAN + " CASCADE");
    schemaService.invalidate();
  }

  @Test
  void existingTenantNameIsAConflictThatSaysItAlreadyExists() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");

    mockMvc
        .perform(post("/api/tennants").param("name", TENANT_A).cookie(founder))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("Tenant name 'tenant_a' already exists."));
  }

  @Test
  void reservedAndMalformedNamesAreBadRequestsAndLeaveTheRegistryUntouched() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");

    for (String name : new String[] {"public", "pg_catalog", "pg_custom", "Bad-Name", "ab"}) {
      int rowsBefore = tenantRows(name);
      mockMvc
          .perform(post("/api/tennants").param("name", name).cookie(founder))
          .andExpect(status().isBadRequest());
      assertThat(tenantRows(name)).as(name).isEqualTo(rowsBefore);
    }
  }

  @Test
  void reservedNameExplainsWhy() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");

    mockMvc
        .perform(post("/api/tennants").param("name", "public").cookie(founder))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Tenant name 'public' is reserved."));
  }

  @Test
  void schemaWithoutARegistryRowIsNotAdoptedOrDropped() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    jdbcTemplate.execute("CREATE SCHEMA " + ORPHAN);
    jdbcTemplate.execute("CREATE TABLE " + ORPHAN + ".precious (id int)");
    jdbcTemplate.execute("INSERT INTO " + ORPHAN + ".precious VALUES (1)");

    mockMvc
        .perform(post("/api/tennants").param("name", ORPHAN).cookie(founder))
        .andExpect(status().isConflict());

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + ORPHAN + ".precious", Integer.class))
        .isEqualTo(1);
    assertThat(tenantRows(ORPHAN)).isZero();
  }

  @Test
  void builtInSchemaNamesCannotBeUsedAsTenantNames() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");

    mockMvc
        .perform(post("/api/tennants").param("name", "information_schema").cookie(founder))
        .andExpect(status().isConflict());

    assertThat(tenantRows("information_schema")).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_name = 'projects'"
                    + " AND table_schema = 'information_schema'",
                Integer.class))
        .isZero();
  }

  @Test
  void failedCopyOfTheAdminDropsTheSchemaReleasesTheNameAndResetsTheAdmin() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    doThrow(new IllegalStateException("copy failed"))
        .when(tennantCreationUtil)
        .copyUserToTenant(any());

    mockMvc
        .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(founder))
        .andExpect(status().is5xxServerError());

    assertThat(schemaCount(NEW_TENANT)).isZero();
    assertThat(tenantRows(NEW_TENANT)).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM public.users WHERE email = 'founder@x.io'", String.class))
        .isEqualTo("public");
  }

  @Test
  void failureOfTheCompensationStillDropsTheSchema() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    doThrow(new IllegalStateException("copy failed"))
        .when(tennantCreationUtil)
        .copyUserToTenant(any());
    doThrow(new IllegalStateException("compensation failed"))
        .when(tennantCreationUtil)
        .compensation(any(), anyInt());

    mockMvc
        .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(founder))
        .andExpect(status().is5xxServerError());

    // The registry row stays (its release failed), but the half-built schema must not.
    assertThat(schemaCount(NEW_TENANT)).isZero();
    assertThat(tenantRows(NEW_TENANT)).isEqualTo(1);
  }

  @Test
  void adminAlreadyOwningATenantRowIsNotReportedAsANameConflict() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    Integer founderId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM public.users WHERE email = 'founder@x.io'", Integer.class);
    // admin_id is unique too: this makes the insert for NEW_TENANT violate that constraint.
    jdbcTemplate.update(
        "INSERT INTO public.tennants (name, status, admin_id) VALUES ('other_company', TRUE, ?)",
        founderId);

    int status =
        mockMvc
            .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(founder))
            .andReturn()
            .getResponse()
            .getStatus();

    assertThat(status).isNotEqualTo(409);
    assertThat(schemaCount(NEW_TENANT)).isZero();
    assertThat(tenantRows(NEW_TENANT)).isZero();
  }

  @Test
  void cacheDoesNotKeepTheHalfBuiltTenantAfterAFailedCreation() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    AtomicBoolean cachedWhileHalfBuilt = new AtomicBoolean();
    doAnswer(
            invocation -> {
              // Another request loads the schema list while the half-built schema exists.
              cachedWhileHalfBuilt.set(loadSchemasOnAnotherThread().contains(NEW_TENANT));
              throw new IllegalStateException("copy failed");
            })
        .when(tennantCreationUtil)
        .copyUserToTenant(any());

    mockMvc
        .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(founder))
        .andExpect(status().is5xxServerError());

    assertThat(cachedWhileHalfBuilt).isTrue();
    assertThat(schemaService.getSchemas()).doesNotContain(NEW_TENANT);
  }

  @Test
  void unexpectedFailureOfTheSchemaClaimReleasesTheNameAndCreatesNothing() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    doThrow(new DataAccessResourceFailureException("db down"))
        .when(jdbcTemplateSpy)
        .execute("CREATE SCHEMA " + NEW_TENANT);

    int status =
        mockMvc
            .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(founder))
            .andReturn()
            .getResponse()
            .getStatus();

    // Only a duplicate schema is a conflict; any other failure must not look like one.
    assertThat(status).isBetween(500, 599);
    assertThat(schemaCount(NEW_TENANT)).isZero();
    assertThat(tenantRows(NEW_TENANT)).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM public.users WHERE email = 'founder@x.io'", String.class))
        .isEqualTo("public");
  }

  @Test
  void schemaThatAppearsAfterTheValidationIsNeitherAdoptedNorDropped() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    // Created between the name validation and the schema creation, e.g. by a script.
    doAnswer(
            invocation -> {
              jdbcTemplate.execute("CREATE SCHEMA " + ORPHAN);
              jdbcTemplate.execute("CREATE TABLE " + ORPHAN + ".precious (id int)");
              jdbcTemplate.execute("INSERT INTO " + ORPHAN + ".precious VALUES (1)");
              return invocation.callRealMethod();
            })
        .when(tennantCreationUtil)
        .savePublicMetadata(anyString(), anyInt());

    mockMvc
        .perform(post("/api/tennants").param("name", ORPHAN).cookie(founder))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("Schema '" + ORPHAN + "' already exists"));

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + ORPHAN + ".precious", Integer.class))
        .isEqualTo(1);
    // The name claimed in the registry is released and the admin is back in public.
    assertThat(tenantRows(ORPHAN)).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM public.users WHERE email = 'founder@x.io'", String.class))
        .isEqualTo("public");
  }

  @Test
  void rollbackOfAFailedCreationLeavesUnrelatedSchemasAlone() throws Exception {
    Cookie founder = registerAndLogin("founder@x.io");
    jdbcTemplate.execute("CREATE SCHEMA " + ORPHAN);
    jdbcTemplate.execute("CREATE TABLE " + ORPHAN + ".precious (id int)");
    doThrow(new IllegalStateException("copy failed"))
        .when(tennantCreationUtil)
        .copyUserToTenant(any());

    mockMvc
        .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(founder))
        .andExpect(status().is5xxServerError());

    assertThat(schemaCount(NEW_TENANT)).isZero();
    assertThat(schemaCount(ORPHAN)).isEqualTo(1);
  }

  // Another thread, because inside the request's transaction invalidate() waits for the commit.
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
