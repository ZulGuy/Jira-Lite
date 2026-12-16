package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.implementation.JwtService;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** Requests go through the real security filter chain, so the tenant comes only from the JWT. */
@AutoConfigureMockMvc
class TenantHttpIsolationTests extends AbstractTenantIntegrationTest {

  private static final int THREADS = 10;
  private static final int REQUESTS_PER_THREAD = 20;

  @Autowired MockMvc mockMvc;
  @Autowired JwtService jwtService;

  private User alice;
  private User bob;
  private int sharedTaskId;
  private int taskOnlyInA;

  @BeforeEach
  void seedData() {
    alice = createUser(TENANT_A, "alice@tenant_a");
    bob = createUser(TENANT_B, "bob@tenant_b");
    int projectInA = createProject(TENANT_A, "alpha");
    int projectInB = createProject(TENANT_B, "bravo");
    sharedTaskId = createTask(TENANT_A, projectInA, alice, "first task of A");
    taskOnlyInA = createTask(TENANT_A, projectInA, alice, "second task of A");
    createTask(TENANT_B, projectInB, bob, "first task of B");
  }

  @Test
  void eachUserSeesOnlyTheirTenantsProjects() throws Exception {
    mockMvc
        .perform(get("/api/projects").cookie(jwtCookie(alice, TENANT_A)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].name", contains("alpha")));
    mockMvc
        .perform(get("/api/projects").cookie(jwtCookie(bob, TENANT_B)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].name", contains("bravo")));
  }

  @Test
  void sameTaskIdReturnsTheCallersOwnTask() throws Exception {
    mockMvc
        .perform(get("/api/tasks/{id}", sharedTaskId).cookie(jwtCookie(bob, TENANT_B)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary").value("first task of B"));
  }

  @Test
  void taskThatExistsOnlyInTenantAIsNotFoundForTenantB() throws Exception {
    mockMvc
        .perform(get("/api/tasks/{id}", taskOnlyInA).cookie(jwtCookie(bob, TENANT_B)))
        .andExpect(status().isNotFound())
        .andExpect(content().string(not(containsString("second task of A"))));
  }

  @Test
  void signedTokenPointingAtAnotherTenantIsRejected() throws Exception {
    mockMvc
        .perform(get("/api/projects").cookie(jwtCookie(alice, TENANT_B)))
        .andExpect(status().isForbidden());
  }

  @Test
  void signedTokenWithUnknownTenantIsRejected() throws Exception {
    // With a registry row, a fallback to the public schema would authenticate the request.
    createRegistryUser("alice@tenant_a", TENANT_A);

    mockMvc
        .perform(get("/api/projects").cookie(jwtCookie(alice, "tenant_missing")))
        .andExpect(status().isForbidden());
  }

  @Test
  void tenantHeaderWithoutTokenGivesNoAccess() throws Exception {
    mockMvc
        .perform(get("/api/projects").header("X-Tenant-Id", TENANT_A))
        .andExpect(status().isForbidden());
  }

  @Test
  void tenantContextIsClearedAfterEveryRequest() throws Exception {
    mockMvc
        .perform(get("/api/projects").cookie(jwtCookie(alice, TENANT_A)))
        .andExpect(status().isOk());
    assertThat(TenantContext.getTenantId()).isNull();

    mockMvc
        .perform(get("/api/projects").header("X-Tenant-Id", TENANT_A))
        .andExpect(status().isForbidden());
    assertThat(TenantContext.getTenantId()).isNull();
  }

  @Test
  void concurrentRequestsNeverSeeTheOtherTenant() throws Exception {
    Cookie aliceCookie = jwtCookie(alice, TENANT_A);
    Cookie bobCookie = jwtCookie(bob, TENANT_B);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(THREADS);
    try {
      List<Future<?>> workers = new ArrayList<>();
      for (int i = 0; i < THREADS; i++) {
        int offset = i;
        workers.add(
            executor.submit(
                () -> {
                  start.await();
                  for (int request = 0; request < REQUESTS_PER_THREAD; request++) {
                    // Each thread alternates tenants, so a reused thread or connection would show
                    // up.
                    boolean asAlice = (offset + request) % 2 == 0;
                    mockMvc
                        .perform(get("/api/projects").cookie(asAlice ? aliceCookie : bobCookie))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[*].name", contains(asAlice ? "alpha" : "bravo")));
                    assertThat(TenantContext.getTenantId()).isNull();
                  }
                  return null;
                }));
      }
      start.countDown();
      for (Future<?> worker : workers) {
        worker.get(60, TimeUnit.SECONDS);
      }
    } finally {
      executor.shutdownNow();
    }
  }

  private Cookie jwtCookie(User user, String tenant) {
    return new Cookie("jwt", jwtService.generateToken(Map.of("tennantId", tenant), user));
  }
}
