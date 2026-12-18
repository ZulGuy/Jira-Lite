package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.utils.TennantCreationUtil;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Two users creating the same tenant name at once: one wins, the other must not harm it. */
@AutoConfigureMockMvc
class ParallelTenantCreationTests extends AbstractTenantIntegrationTest {

  private static final String NEW_TENANT = "tenant_race";

  @Autowired MockMvc mockMvc;
  @MockitoSpyBean TennantCreationUtil tennantCreationUtil;

  @AfterEach
  void cleanUp() {
    TenantContext.clear();
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + NEW_TENANT + " CASCADE");
    schemaService.invalidate();
  }

  @Test
  void onlyOneOfTwoSimultaneousCreationsWinsAndTheLoserLeavesItsTenantIntact() throws Exception {
    Cookie first = registerAndLogin("first@x.io");
    Cookie second = registerAndLogin("second@x.io");
    // Both requests pass the name validation before either one writes to the registry.
    CyclicBarrier bothValidated = new CyclicBarrier(2);
    doAnswer(
            invocation -> {
              bothValidated.await(10, TimeUnit.SECONDS);
              return invocation.callRealMethod();
            })
        .when(tennantCreationUtil)
        .savePublicMetadata(
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt());

    List<Integer> statuses = createConcurrently(first, second);

    assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    assertThat(schemaCount()).isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + NEW_TENANT + ".users", Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM public.tennants WHERE name = ?", Integer.class, NEW_TENANT))
        .isEqualTo(1);
  }

  private List<Integer> createConcurrently(Cookie first, Cookie second) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      List<Future<Integer>> futures = new ArrayList<>();
      for (Cookie cookie : List.of(first, second)) {
        Callable<Integer> request =
            () ->
                mockMvc
                    .perform(post("/api/tennants").param("name", NEW_TENANT).cookie(cookie))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        futures.add(pool.submit(request));
      }
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> future : futures) {
        statuses.add(future.get(30, TimeUnit.SECONDS));
      }
      return statuses;
    } finally {
      pool.shutdownNow();
    }
  }

  private Cookie registerAndLogin(String email) throws Exception {
    String body = "{\"email\":\"%s\",\"password\":\"secret-password\"}".formatted(email);
    mockMvc.perform(
        post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body));
    return mockMvc
        .perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
        .andReturn()
        .getResponse()
        .getCookie("jwt");
  }

  private int schemaCount() {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM information_schema.schemata WHERE schema_name = ?",
        Integer.class,
        NEW_TENANT);
  }
}
