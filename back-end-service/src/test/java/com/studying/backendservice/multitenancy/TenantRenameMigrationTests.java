package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class TenantRenameMigrationTests {

  private static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
  private static final int CHANGESETS_BEFORE_RENAME = 2;

  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @Test
  void renamingKeepsExistingDataAndRelations() throws Exception {
    try (Connection connection =
        DriverManager.getConnection(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
      Liquibase liquibase =
          new Liquibase(
              CHANGELOG,
              new ClassLoaderResourceAccessor(),
              DatabaseFactory.getInstance()
                  .findCorrectDatabaseImplementation(new JdbcConnection(connection)));
      liquibase.update(CHANGESETS_BEFORE_RENAME, "");
      connection.setAutoCommit(true);
      execute(
          connection,
          "INSERT INTO public.tennants (name) VALUES ('acme')",
          "INSERT INTO public.users (email, username, password, role, tenant_name)"
              + " VALUES ('a@acme.test', 'alice', 'x', 'ADMIN', 'acme')",
          "INSERT INTO public.invitation_token (email, token, tennant, expires_at)"
              + " VALUES ('b@acme.test', 't1', 'acme', NOW())");

      liquibase.update("");
      connection.setAutoCommit(true);

      assertThat(
              single(
                  connection,
                  "SELECT t.name FROM public.tenants t"
                      + " JOIN public.users u ON u.tenant_name = t.name"
                      + " JOIN public.invitation_token i ON i.tenant = t.name"))
          .isEqualTo("acme");
      // The next id still comes from the renamed sequence.
      execute(connection, "INSERT INTO public.tenants (name) VALUES ('globex')");
      assertThat(
              single(
                  connection,
                  "SELECT count(*) FROM pg_class c WHERE c.relnamespace = 'public'::regnamespace"
                      + " AND c.relname LIKE '%tennant%'"))
          .isEqualTo("0");
      assertThat(
              single(
                  connection, "SELECT count(*) FROM pg_constraint WHERE conname LIKE '%tennant%'"))
          .isEqualTo("0");
    }
  }

  private static void execute(Connection connection, String... statements) throws Exception {
    try (Statement statement = connection.createStatement()) {
      for (String sql : statements) {
        statement.execute(sql);
      }
    }
  }

  private static String single(Connection connection, String sql) throws Exception {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      assertThat(result.next()).isTrue();
      return result.getString(1);
    }
  }
}
