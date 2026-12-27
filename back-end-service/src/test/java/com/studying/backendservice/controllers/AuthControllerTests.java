package com.studying.backendservice.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studying.backendservice.configurations.CommonExceptionHandler;
import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.UserDTO;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.UserService;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.Role;
import com.studying.backendservice.utils.TenantUtils;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
public class AuthControllerTests {

  @Mock AuthenticationManager authenticationManager;
  @Mock JwtService jwtService;
  @Mock UserService userService;
  @Mock TenantUtils tenantUtils;
  @Mock PasswordEncoder passwordEncoder;
  MockMvc mockMvc;

  @BeforeEach
  void setup() {
    AuthController controller =
        new AuthController(
            authenticationManager, jwtService, userService, tenantUtils, passwordEncoder);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new CommonExceptionHandler())
            .build();
  }

  @AfterEach
  void clearTenantContext() {
    TenantContext.clear();
  }

  @Test
  void loginSuccessSetsTenantContextAndReturnsJwtCookie() throws Exception {
    // given
    var userDto = new UserDTO(1, "test@test", "test@test", true, Role.ROLE_USER, "test_tenant");
    var user = new User("test@test", null, "test@test", "test_tenant", Role.ROLE_USER);
    var authResult = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    when(userService.findByUsername("test@test")).thenReturn(Optional.of(userDto));
    when(authenticationManager.authenticate(any(Authentication.class))).thenReturn(authResult);
    when(jwtService.generateToken(any(), eq(user))).thenReturn("token_hash");
    var requestBody = """
        {"email":"test@test","password":"test1234"}""";
    // when
    mockMvc
        .perform(
            post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(requestBody))
        // then
        .andExpect(status().isOk())
        .andExpect(cookie().exists("jwt"))
        .andExpect(cookie().value("jwt", "token_hash"));
  }

  @Test
  void loginWithUnknownEmailIsUnauthorized() throws Exception {
    // given
    when(userService.findByUsername("test@test")).thenReturn(Optional.empty());
    var requestBody = """
        {"email":"test@test","password":"test1234"}""";
    // when
    mockMvc
        .perform(
            post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(requestBody))
        // then
        .andExpect(status().isUnauthorized());
  }

  @Test
  void loginWithUnknownEmailStillChecksAPasswordHash() throws Exception {
    // given
    when(passwordEncoder.encode(any())).thenReturn("dummy-hash");
    mockMvc =
        MockMvcBuilders.standaloneSetup(
                new AuthController(
                    authenticationManager, jwtService, userService, tenantUtils, passwordEncoder))
            .setControllerAdvice(new CommonExceptionHandler())
            .build();
    when(userService.findByUsername("test@test")).thenReturn(Optional.empty());
    // when
    mockMvc.perform(
        post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"test@test\",\"password\":\"test1234\"}"));
    // then: the cost of a password check is paid, so timing does not reveal the missing account
    verify(passwordEncoder).matches("test1234", "dummy-hash");
  }

  @Test
  void logoutSuccessDeletesJwtCookie() throws Exception {
    // given
    // when
    mockMvc
        .perform(post("/api/auth/logout"))
        // then
        .andExpect(status().isOk())
        .andExpect(content().string("Logged out"))
        .andExpect(cookie().exists("jwt"))
        .andExpect(cookie().value("jwt", ""))
        .andExpect(cookie().maxAge("jwt", 0))
        .andExpect(cookie().path("jwt", "/"))
        .andExpect(cookie().httpOnly("jwt", true));
  }

  @Test
  void registerSuccessCreatesNewUser() throws Exception {
    // given
    when(userService.findByUsername("test@test")).thenReturn(Optional.empty());
    var requestBody = """
        {"email":"test@test","password":"test1234"}""";
    // when
    mockMvc
        .perform(
            post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(requestBody))
        // then
        .andExpect(status().isOk())
        .andExpect(content().string("User registered successfully"));
    verify(userService).register("test@test", "test@test", "test1234", "public");
  }

  @Test
  void registerFailCreatesBadRequestResponseEntity() throws Exception {
    // given
    var userDto = new UserDTO(1, "test@test", "test@test", true, Role.ROLE_USER, "test_tenant");
    when(userService.findByUsername("test@test")).thenReturn(Optional.of(userDto));
    var requestBody = """
        {"email":"test@test","password":"test1234"}""";
    // when
    mockMvc
        .perform(
            post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(requestBody))
        // then
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Username already exists"));
  }
}
