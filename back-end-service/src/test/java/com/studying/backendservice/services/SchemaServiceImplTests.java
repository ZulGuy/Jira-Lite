package com.studying.backendservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.studying.backendservice.services.implementation.SchemaServiceImpl;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class SchemaServiceImplTests {

  @Mock JdbcTemplate jdbcTemplate;
  SchemaServiceImpl schemaService;

  @BeforeEach
  void setup() {
    lenient()
        .when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
        .thenReturn(List.of("public", "tenant_a"));
    schemaService = new SchemaServiceImpl(jdbcTemplate);
  }

  @AfterEach
  void clearSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void schemasAreLoadedOnceAndServedFromTheCache() {
    assertThat(schemaService.getSchemas()).containsExactlyInAnyOrder("public", "tenant_a");
    schemaService.getSchemas();
    schemaService.getSchemas();

    verify(jdbcTemplate, times(1)).queryForList(anyString(), eq(String.class));
  }

  @Test
  void invalidateOutsideATransactionForcesAReload() {
    schemaService.getSchemas();

    schemaService.invalidate();
    schemaService.getSchemas();

    verify(jdbcTemplate, times(2)).queryForList(anyString(), eq(String.class));
  }

  @Test
  void invalidateInsideATransactionWaitsForTheCommit() {
    schemaService.getSchemas();
    TransactionSynchronizationManager.initSynchronization();

    schemaService.invalidate();
    // A concurrent request before the commit must still be served from the cache,
    // otherwise it could reload the not yet committed state and cache it again.
    schemaService.getSchemas();
    verify(jdbcTemplate, times(1)).queryForList(anyString(), eq(String.class));

    commit();
    schemaService.getSchemas();
    verify(jdbcTemplate, times(2)).queryForList(anyString(), eq(String.class));
  }

  @Test
  void rolledBackTransactionKeepsTheCache() {
    schemaService.getSchemas();
    TransactionSynchronizationManager.initSynchronization();

    schemaService.invalidate();
    for (TransactionSynchronization synchronization :
        List.copyOf(TransactionSynchronizationManager.getSynchronizations())) {
      synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
    }
    schemaService.getSchemas();

    verify(jdbcTemplate, times(1)).queryForList(anyString(), eq(String.class));
  }

  @Test
  void returnedSetCannotBeModified() {
    var schemas = schemaService.getSchemas();

    org.junit.jupiter.api.Assertions.assertThrows(
        UnsupportedOperationException.class, () -> schemas.add("injected"));
  }

  @Test
  void loadStartedBeforeAnInvalidationDoesNotRepopulateTheCache() throws Exception {
    CountDownLatch loading = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger queries = new AtomicInteger();
    when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
        .thenAnswer(
            invocation -> {
              if (queries.getAndIncrement() == 0) {
                // The first load sees the state from before the tenant was deleted.
                loading.countDown();
                release.await();
                return List.of("public", "deleted_tenant");
              }
              return List.of("public");
            });
    Thread loader = new Thread(schemaService::getSchemas);
    loader.start();
    assertThat(loading.await(5, TimeUnit.SECONDS)).isTrue();

    schemaService.invalidate();
    release.countDown();
    loader.join(5000);

    // The stale result must have been dropped, so this call reloads the current state.
    assertThat(schemaService.getSchemas()).containsExactly("public");
    assertThat(queries.get()).isEqualTo(2);
  }

  private void commit() {
    for (TransactionSynchronization synchronization :
        List.copyOf(TransactionSynchronizationManager.getSynchronizations())) {
      synchronization.afterCommit();
    }
  }
}
