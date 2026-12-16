package com.studying.backendservice.multitenancy;

import org.testcontainers.containers.PostgreSQLContainer;

/** One PostgreSQL container for all tenant isolation tests; Ryuk removes it when the JVM exits. */
final class SharedPostgres {

  static final PostgreSQLContainer<?> INSTANCE =
      new PostgreSQLContainer<>("postgres:16")
          .withDatabaseName("jiralite")
          .withUsername("test")
          .withPassword("test");

  static {
    INSTANCE.start();
  }

  private SharedPostgres() {}
}
