package com.studying.backendservice.controllers;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.ForgotPasswordRequest;
import com.studying.backendservice.dto.ResetPasswordRequest;
import com.studying.backendservice.services.implementation.EmailService;
import com.studying.backendservice.services.implementation.PasswordResetService;
import com.studying.backendservice.utils.LinkCreator;
import jakarta.validation.Valid;
import java.util.HashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/auth")
public class PasswordResetController {

  private final PasswordResetService resetService;
  private final EmailService emailService;
  private final LinkCreator linkCreator;

  @Autowired
  public PasswordResetController(
      PasswordResetService resetService, EmailService emailService, LinkCreator linkCreator) {
    this.resetService = resetService;
    this.emailService = emailService;
    this.linkCreator = linkCreator;
  }

  @PostMapping("/forgot-password")
  public ResponseEntity<?> sendResetLink(@RequestBody @Valid ForgotPasswordRequest payload) {
    // This endpoint is public, so the tenant must not come from the X-Tenant-Id header.
    TenantContext.setTenantId("public");
    String email = payload.email();
    try {
      String token = resetService.createResetToken(email);
      String resetLink = linkCreator.createResetPasswordLink(token);
      emailService.sendHtmlEmail(email, "Reset Password", "Click here: " + resetLink);
    } catch (UsernameNotFoundException e) {
      // Same answer as for a known email, so the response does not reveal which accounts exist.
      log.info("Password reset requested for an unknown email");
    }
    return ResponseEntity.ok()
        .body(
            new HashMap<>() {
              {
                put("message", "If the account exists, a reset link has been sent.");
              }
            });
  }

  @PostMapping("/reset-password")
  public ResponseEntity<?> reset(@RequestBody @Valid ResetPasswordRequest payload) {
    TenantContext.setTenantId("public");
    resetService.resetPassword(payload.getToken(), payload.getNewPassword());
    return ResponseEntity.ok()
        .body(
            new HashMap<>() {
              {
                put("message", "Password changed successfully.");
              }
            });
  }
}
