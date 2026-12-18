package com.studying.backendservice.services.implementation;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.studying.backendservice.services.SchemaService;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class SchemaServiceImpl implements SchemaService {

  private static final String CACHE_KEY = "schemas";
  private static final String SQL =
      "SELECT schema_name FROM information_schema.schemata"
          + " WHERE schema_name NOT LIKE 'pg\\_%' AND schema_name <> 'information_schema'";
  // The cache lives in this JVM. Invalidation after a tenant is created or deleted only reaches the
  // instance that handled the request, so with several backend instances the others keep the old
  // list until it expires after 5 minutes. A deleted tenant could stay accepted there for that
  // long. The compose setup runs a single instance; shared invalidation (for example a short TTL
  // or a message to every instance) would be needed before scaling out.
  private final Cache<String, Set<String>> schemaCache;
  private final JdbcTemplate jdbcTemplate;
  private long generation;

  @Autowired
  public SchemaServiceImpl(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
    this.schemaCache =
        Caffeine.newBuilder()
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .maximumSize(1)
            .recordStats()
            .build();
  }

  @Override
  public Set<String> getSchemas() {
    Set<String> schemas = this.schemaCache.getIfPresent(CACHE_KEY);
    if (schemas != null) {
      return schemas;
    }
    long startedAt = currentGeneration();
    Set<String> loaded = Set.copyOf(jdbcTemplate.queryForList(SQL, String.class));
    synchronized (this) {
      if (generation == startedAt) {
        schemaCache.put(CACHE_KEY, loaded);
      }
    }
    return loaded;
  }

  private synchronized long currentGeneration() {
    return generation;
  }

  @Override
  public synchronized void invalidate() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              bumpAndClear();
            }
          });
    } else {
      bumpAndClear();
    }
  }

  private synchronized void bumpAndClear() {
    generation++;
    schemaCache.invalidateAll();
  }
}
