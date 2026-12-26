package com.studying.backendservice.services.implementation;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.InviteRegisterRequest;
import com.studying.backendservice.entities.tenantentities.InvitationToken;
import com.studying.backendservice.exceptions.ConflictException;
import com.studying.backendservice.repositories.tenantrepos.InvitationTokenRepository;
import com.studying.backendservice.repositories.tenantrepos.UserRepository;
import com.studying.backendservice.services.UserService;
import com.studying.backendservice.utils.LinkCreator;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class InvitationService {

  private final InvitationTokenRepository tokenRepo;
  private final JavaMailSender mailSender;
  private final UserRepository userRepository;
  private final LinkCreator linkCreator;
  private final UserService userService;

  @Autowired
  public InvitationService(
      InvitationTokenRepository tokenRepo,
      JavaMailSender mailSender,
      UserRepository userRepository,
      LinkCreator linkCreator,
      UserService userService) {
    this.tokenRepo = tokenRepo;
    this.mailSender = mailSender;
    this.userRepository = userRepository;
    this.linkCreator = linkCreator;
    this.userService = userService;
  }

  public void sendInvitation(String email) {
    String currentTenant = TenantContext.getTenantId();
    TenantContext.setTenantId("public");
    if (userRepository.existsByEmail(email)
        && userRepository.findByEmail(email).isPresent()
        && !userRepository.findByEmail(email).get().getTenant().equals("public")) {
      throw new ConflictException("A user with this email is already registered.");
    }
    if (tokenRepo.existsByEmailAndUsedFalse(email)) {
      throw new IllegalArgumentException("An invitation has already been sent");
    }

    String token = UUID.randomUUID().toString();
    InvitationToken invitation = new InvitationToken();
    invitation.setEmail(email);
    invitation.setToken(token);
    invitation.setExpiresAt(LocalDateTime.now().plusDays(2));
    invitation.setUsed(false);
    invitation.setTenant(currentTenant);

    tokenRepo.save(invitation);

    String link = linkCreator.createInvitationLink(token);

    String html =
        "<h3>You have been invited</h3>"
            + "<p>Follow the link to complete your registration:</p>"
            + "<a href=\""
            + link
            + "\">"
            + link
            + "</a>";

    sendHtmlEmail(email, "You have been invited", html);
    TenantContext.setTenantId(currentTenant);
  }

  public boolean validateToken(String token) {
    String currentTenant = TenantContext.getTenantId();
    TenantContext.setTenantId("public");
    boolean result =
        tokenRepo
            .findByToken(token)
            .filter(t -> !t.isUsed() && t.getExpiresAt().isAfter(LocalDateTime.now()))
            .isPresent();
    TenantContext.setTenantId(currentTenant);
    return result;
  }

  public String getEmailByToken(String token) {
    String currentTenant = TenantContext.getTenantId();
    TenantContext.setTenantId("public");
    String email =
        tokenRepo
            .findByToken(token)
            .map(InvitationToken::getEmail)
            .orElseThrow(() -> new IllegalArgumentException("Invalid token"));
    TenantContext.setTenantId(currentTenant);
    return email;
  }

  public String getTenantByToken(String token) {
    String currentTenant = TenantContext.getTenantId();
    TenantContext.setTenantId("public");
    String tenant =
        tokenRepo
            .findByToken(token)
            .map(InvitationToken::getTenant)
            .orElseThrow(() -> new IllegalArgumentException("Invalid token"));
    TenantContext.setTenantId(currentTenant);
    return tenant;
  }

  public void markUsed(String token) {
    String currentTenant = TenantContext.getTenantId();
    TenantContext.setTenantId("public");
    InvitationToken invitation =
        tokenRepo
            .findByToken(token)
            .orElseThrow(() -> new IllegalArgumentException("Invalid token"));
    invitation.setUsed(true);
    tokenRepo.save(invitation);
    TenantContext.setTenantId(currentTenant);
  }

  public boolean registerUserByInvitation(InviteRegisterRequest payload, String token) {
    if (!validateToken(token)) {
      return false;
    }
    String email = getEmailByToken(token);
    String tenant = getTenantByToken(token);
    userService.joinByInvitation(email, payload.getPassword(), tenant);
    markUsed(token);
    return true;
  }

  private void sendHtmlEmail(String to, String subject, String htmlContent) {
    MimeMessage message = mailSender.createMimeMessage();
    try {
      MimeMessageHelper helper = new MimeMessageHelper(message, true);
      helper.setTo(to);
      helper.setSubject(subject);
      helper.setText(htmlContent, true);
      mailSender.send(message);
    } catch (Exception e) {
      log.info("Failed to send invitation: {}", e.getMessage());
    }
  }
}
