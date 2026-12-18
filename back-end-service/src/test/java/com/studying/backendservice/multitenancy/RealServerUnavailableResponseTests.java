package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;

import com.studying.backendservice.services.SchemaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** MockMvc has no error dispatch, so the 503 is checked over real HTTP in an embedded server. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealServerUnavailableResponseTests {

  @Autowired TestRestTemplate rest;
  @MockitoSpyBean SchemaService schemaService;

  @DynamicPropertySource
  static void configureProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.public.url", SharedPostgres.INSTANCE::getJdbcUrl);
    registry.add("spring.datasource.public.username", SharedPostgres.INSTANCE::getUsername);
    registry.add("spring.datasource.public.password", SharedPostgres.INSTANCE::getPassword);
    registry.add("spring.datasource.tenant.url", SharedPostgres.INSTANCE::getJdbcUrl);
    registry.add("spring.datasource.tenant.username", SharedPostgres.INSTANCE::getUsername);
    registry.add("spring.datasource.tenant.password", SharedPostgres.INSTANCE::getPassword);
    registry.add("spring.liquibase.enabled", () -> "true");
    registry.add("jwt.secret", () -> "test-jwt-secret-for-integration-tests");
    registry.add("spring.mail.username", () -> "test@example.com");
    registry.add("spring.mail.password", () -> "unused");
    registry.add("frontend.registration-link", () -> "http://localhost/register");
  }

  @Test
  void clientReceives503WhenTheSchemaListCannotBeRead() {
    doThrow(new DataAccessResourceFailureException("db down")).when(schemaService).getSchemas();
    HttpHeaders headers = new HttpHeaders();
    headers.add("X-Tenant-Id", "tenant_a");

    ResponseEntity<String> response =
        rest.exchange("/api/projects", HttpMethod.GET, new HttpEntity<>(headers), String.class);

    assertThat(response.getStatusCode().value()).isEqualTo(503);
  }
}
