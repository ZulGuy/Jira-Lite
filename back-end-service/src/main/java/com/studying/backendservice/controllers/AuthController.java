package com.studying.backendservice.controllers;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.AuthRequest;
import com.studying.backendservice.dto.AuthResponse;
import com.studying.backendservice.dto.UserDTO;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.services.UserService;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.TenantUtils;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/auth")
public class AuthController {

  private final AuthenticationManager authenticationManager;
  private final JwtService jwtService;
  private final UserService userService;
  private final TenantUtils tenantUtils;
  private final PasswordEncoder passwordEncoder;
  // Hash of a throwaway password, checked when the email is unknown so that the response takes as
  // long as one for a wrong password.
  private final String dummyHash;

  @Autowired
  public AuthController(
      AuthenticationManager authenticationManager,
      JwtService jwtService,
      UserService userService,
      TenantUtils tenantUtils,
      PasswordEncoder passwordEncoder) {
    this.authenticationManager = authenticationManager;
    this.jwtService = jwtService;
    this.userService = userService;
    this.tenantUtils = tenantUtils;
    this.passwordEncoder = passwordEncoder;
    this.dummyHash = passwordEncoder.encode("timing-equalizer");
  }

  @PostMapping(
      value = "/login",
      consumes = MediaType.APPLICATION_JSON_VALUE,
      produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<AuthResponse> login(@RequestBody @Valid AuthRequest request) {
    tenantUtils.setTenant("public");
    String tenant =
        userService
            .findByUsername(request.getEmail())
            .orElseThrow(
                () -> {
                  passwordEncoder.matches(request.getPassword(), dummyHash);
                  return new BadCredentialsException("Unknown email");
                })
            .getTenant();
    tenantUtils.setTenant(tenant);
    log.info("request login {}", request.getEmail());
    log.info("TenantContext: {}", TenantContext.getTenantId());
    Authentication authentication =
        authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword()));
    log.info("request login {}", request.getEmail());
    var user = (User) authentication.getPrincipal();
    Map<String, Object> claims = new HashMap<>();
    claims.put("tenantId", user.getTenant());
    claims.put("role", user.getAuthorities());
    String token = jwtService.generateToken(claims, user);
    ResponseCookie jwtCookie =
        ResponseCookie.from("jwt", token)
            .httpOnly(true)
            .secure(false)
            .path("/")
            .maxAge(24 * 60 * 60)
            .sameSite("Lax")
            .build();

    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, jwtCookie.toString())
        .body(new AuthResponse(token));
  }

  @PostMapping("/logout")
  public ResponseEntity<?> logout() {
    ResponseCookie deleteCookie =
        ResponseCookie.from("jwt", "")
            .httpOnly(true)
            .secure(false)
            .path("/")
            .maxAge(0)
            .sameSite("Lax")
            .build();

    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, deleteCookie.toString())
        .body("Logged out");
  }

  @PostMapping("/register")
  public ResponseEntity<String> register(@RequestBody @Valid AuthRequest request) {
    tenantUtils.setTenant("public");

    if (userService.findByUsername(request.getEmail()).isPresent()) {
      return ResponseEntity.badRequest().body("Username already exists");
    }

    userService.register(request.getEmail(), request.getEmail(), request.getPassword(), "public");
    return ResponseEntity.ok("User registered successfully");
  }

  @GetMapping("/switch-tenant")
  public ResponseEntity<String> switchTenant() {
    Map<String, Object> claimsMap = new HashMap<>();
    User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    claimsMap.put("role", user.getAuthorities());

    if (TenantContext.getTenantId().equals("public")) {
      UserDTO dto =
          userService
              .findByUsername(user.getUsername())
              .orElseThrow(() -> new EntityNotFoundException("User not found"));
      if (dto.getTenant().equals("public")) {
        return ResponseEntity.badRequest().body("User is not in any tenant");
      }
      claimsMap.put("tenantId", dto.getTenant());
      tenantUtils.setTenant(dto.getTenant());
      return getStringResponseEntity(claimsMap, user);
    }
    claimsMap.put("tenantId", "public");
    tenantUtils.setTenant("public");
    return getStringResponseEntity(claimsMap, user);
  }

  @NotNull
  private ResponseEntity<String> getStringResponseEntity(Map<String, Object> claimsMap, User user) {
    String token = jwtService.generateToken(claimsMap, user);
    ResponseCookie jwtCookie =
        ResponseCookie.from("jwt", token)
            .httpOnly(true)
            .secure(false)
            .path("/")
            .maxAge(24 * 60 * 60)
            .sameSite("Lax")
            .build();
    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, jwtCookie.toString())
        .body("Tenant switched to " + TenantContext.getTenantId());
  }
}
