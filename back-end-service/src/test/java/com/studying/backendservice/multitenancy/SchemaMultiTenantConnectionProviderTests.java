package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;

import com.studying.backendservice.configurations.SchemaMultiTenantConnectionProvider;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A pool of exactly one connection guarantees that every borrow below reuses the same physical
 * connection, so any state left on it by one tenant is visible to the next borrower.
 */
class SchemaMultiTenantConnectionProviderTests {

  private HikariDataSource dataSource;
  private SchemaMultiTenantConnectionProvider provider;

  @BeforeEach
  void setUp() throws SQLException {
    dataSource = new HikariDataSource();
    dataSource.setJdbcUrl(SharedPostgres.INSTANCE.getJdbcUrl());
    dataSource.setUsername(SharedPostgres.INSTANCE.getUsername());
    dataSource.setPassword(SharedPostgres.INSTANCE.getPassword());
    dataSource.setMaximumPoolSize(1);
    provider = new SchemaMultiTenantConnectionProvider(dataSource);

    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      for (String schema : new String[] {"pool_a", "pool_b"}) {
        statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        statement.execute("CREATE SCHEMA " + schema);
        statement.execute("CREATE TABLE " + schema + ".marker (owner TEXT NOT NULL)");
        statement.execute("INSERT INTO " + schema + ".marker VALUES ('" + schema + "')");
      }
    }
  }

  @AfterEach
  void tearDown() {
    dataSource.close();
  }

  @Test
  void releasedConnectionReturnsToPoolPointingAtPublicSchema() throws SQLException {
    Connection tenantConnection = provider.getConnection("pool_a");
    provider.releaseConnection("pool_a", tenantConnection);

    Connection next = provider.getAnyConnection();
    try {
      assertThat(next.getSchema()).isEqualTo("public");
    } finally {
      provider.releaseAnyConnection(next);
    }
  }

  @Test
  void reusedConnectionReadsOnlyTheCurrentTenant() throws SQLException {
    assertThat(readMarkerAs("pool_a")).isEqualTo("pool_a");
    assertThat(readMarkerAs("pool_b")).isEqualTo("pool_b");
    assertThat(readMarkerAs("pool_a")).isEqualTo("pool_a");
  }

  private String readMarkerAs(String tenant) throws SQLException {
    Connection connection = provider.getConnection(tenant);
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery("SELECT owner FROM marker")) {
      assertThat(result.next()).isTrue();
      return result.getString("owner");
    } finally {
      provider.releaseConnection(tenant, connection);
    }
  }
}
