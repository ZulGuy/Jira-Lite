package com.studying.backendservice.controllers;

import static org.assertj.core.api.Assertions.assertThat;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.AuthRequest;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;

class NavigationControllerTests {

  private HttpServer server;

  @AfterEach
  void tearDown() {
    server.stop(0);
    TenantContext.clear();
  }

  @Test
  void loginFormForwardsThePasswordToTheLoginEndpoint() throws IOException {
    AtomicReference<String> received = new AtomicReference<>();
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext(
        "/api/auth/login",
        exchange -> {
          received.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          exchange.sendResponseHeaders(200, -1);
          exchange.close();
        });
    server.start();
    AuthRequest request = new AuthRequest();
    request.setEmail("alice@a.io");
    request.setPassword("secret-password");

    new NavigationController("http://localhost:" + server.getAddress().getPort())
        .login(request, new ConcurrentModel());

    assertThat(received.get()).contains("alice@a.io").contains("secret-password");
  }
}
