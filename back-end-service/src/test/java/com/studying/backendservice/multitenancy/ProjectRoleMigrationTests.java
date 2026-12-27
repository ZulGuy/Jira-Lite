package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Project roles used to be stored as enum ordinals; the migration rewrites them to names. */
@Testcontainers
class ProjectRoleMigrationTests {

  private static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
  private static final int CHANGESETS_BEFORE_ROLE_NAMES = 3;

  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @Test
  void ordinalRolesBecomeNamesInEveryTenant() throws Exception {
    try (Connection connection =
        DriverManager.getConnection(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
      Liquibase liquibase =
          new Liquibase(
              CHANGELOG,
              new ClassLoaderResourceAccessor(),
              DatabaseFactory.getInstance()
                  .findCorrectDatabaseImplementation(new JdbcConnection(connection)));
      liquibase.update(CHANGESETS_BEFORE_ROLE_NAMES, "");
      connection.setAutoCommit(true);
      createTenantWithRoles(connection, "acme");
      // A name that only works when the schema identifier is quoted.
      createTenantWithRoles(connection, "Globex");
      // Registered without a schema: the migration must skip it.
      execute(connection, "INSERT INTO public.tenants (name) VALUES ('ghost')");

      liquibase.update("");
      connection.setAutoCommit(true);

      for (String schema : new String[] {"acme", "\"Globex\""}) {
        assertThat(roles(connection, schema))
            .containsExactly("VIEWER", "EDITOR", "EDITOR", "ADMIN");
      }
    }
  }

  private static void createTenantWithRoles(Connection connection, String tenant) throws Exception {
    String schema = "\"" + tenant + "\"";
    String template =
        new ClassPathResource("db/tenant-template.sql").getContentAsString(StandardCharsets.UTF_8);
    execute(
        connection,
        "INSERT INTO public.tenants (name) VALUES ('" + tenant + "')",
        template
            .replace("{schema}.", schema + ".")
            .replace("{schema};", schema + ";")
            .replace("{schema}", tenant),
        "INSERT INTO "
            + schema
            + ".users (email, username, password, role, tenant_name)"
            + " VALUES ('a@a.io', 'alice', 'x', 'ROLE_USER', '"
            + tenant
            + "')",
        "INSERT INTO " + schema + ".projects (name) VALUES ('alpha')",
        "INSERT INTO " + schema + ".project_users (user_id, project_id) VALUES (1, 1)",
        // The last row is already a name and must stay as it is.
        "INSERT INTO "
            + schema
            + ".project_user_roles (project_user_id, role)"
            + " VALUES (1, '0'), (1, '1'), (1, '2'), (1, 'EDITOR')");
  }

  private static List<String> roles(Connection connection, String schema) throws Exception {
    List<String> roles = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        // Updates move rows around, so the order has to come from the value.
        ResultSet result =
            statement.executeQuery(
                "SELECT role FROM "
                    + schema
                    + ".project_user_roles"
                    + " ORDER BY array_position(ARRAY['VIEWER','EDITOR','ADMIN']::varchar[], role)")) {
      while (result.next()) {
        roles.add(result.getString(1));
      }
    }
    return roles;
  }

  private static void execute(Connection connection, String... statements) throws Exception {
    try (Statement statement = connection.createStatement()) {
      for (String sql : statements) {
        statement.execute(sql);
      }
    }
  }
}
