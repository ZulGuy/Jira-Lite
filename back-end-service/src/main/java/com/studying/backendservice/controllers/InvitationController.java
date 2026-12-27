package com.studying.backendservice.controllers;

import com.studying.backendservice.dto.InviteRegisterRequest;
import com.studying.backendservice.exceptions.ConflictException;
import com.studying.backendservice.services.implementation.InvitationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/invitations")
public class InvitationController {
  private final InvitationService invitationService;

  @Autowired
  public InvitationController(InvitationService invitationService) {
    this.invitationService = invitationService;
  }

  @PostMapping("/send")
  @PreAuthorize("@securityService.haveAdminAccess(principal)")
  public ResponseEntity<?> send(@RequestParam @NotBlank @Email String email) {
    invitationService.sendInvitation(email);
    return ResponseEntity.ok("Invitation sent");
  }

  @GetMapping("/validate")
  public ResponseEntity<Boolean> validate(@RequestParam String token) {
    return ResponseEntity.ok(invitationService.validateToken(token));
  }

  @PostMapping("/register")
  public ResponseEntity<?> register(
      @RequestParam String token, @RequestBody @Valid InviteRegisterRequest payload) {
    boolean result;
    try {
      result = invitationService.registerUserByInvitation(payload, token);
    } catch (ConflictException e) {
      return ResponseEntity.badRequest().body(e.getMessage());
    }
    if (!result) {
      return ResponseEntity.badRequest().body("Invalid or already used token");
    }
    return ResponseEntity.ok("User created");
  }
}
