package com.studying.backendservice.services.implementation;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.entities.tenantentities.PasswordResetToken;
import com.studying.backendservice.entities.userentity.PasswordHash;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.repositories.tenantrepos.PasswordResetTokenRepository;
import com.studying.backendservice.repositories.tenantrepos.UserRepository;
import jakarta.transaction.Transactional;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class PasswordResetService {

  private final PasswordResetTokenRepository tokenRepo;
  private final UserRepository userRepo;

  @Autowired
  public PasswordResetService(PasswordResetTokenRepository tokenRepo, UserRepository userRepo) {
    this.tokenRepo = tokenRepo;
    this.userRepo = userRepo;
  }

  @Transactional
  public String createResetToken(String email) {
    User user =
        userRepo
            .findByEmail(email)
            .orElseThrow(() -> new UsernameNotFoundException("User not found"));

    tokenRepo.deleteByUser(user);

    String token = UUID.randomUUID().toString();
    LocalDateTime expiry = LocalDateTime.now().plusHours(2);

    PasswordResetToken resetToken = new PasswordResetToken();
    resetToken.setUser(user);
    resetToken.setToken(token);
    resetToken.setExpiryDate(expiry);

    tokenRepo.save(resetToken);

    log.info("Password reset token created for user {}", user.getId());

    return token;
  }

  public boolean isValidToken(String token) {
    return tokenRepo
        .findByToken(token)
        .filter(t -> t.getExpiryDate().isAfter(LocalDateTime.now()))
        .isPresent();
  }

  public void resetPassword(String token, String newPassword) {
    PasswordResetToken resetToken =
        tokenRepo
            .findByToken(token)
            .orElseThrow(() -> new IllegalArgumentException("Invalid token"));

    if (resetToken.getExpiryDate().isBefore(LocalDateTime.now())) {
      throw new IllegalArgumentException("Token expired");
    }

    User user = resetToken.getUser();
    PasswordHash hash = PasswordHash.encode(newPassword, new BCryptPasswordEncoder());
    user.setPassword(hash);
    userRepo.save(user);
    if (!"public".equals(user.getTenant())) {
      TenantContext.setTenantId(user.getTenant());
      userRepo
          .findByEmail(user.getEmail())
          .ifPresent(
              member -> {
                member.setPassword(hash);
                userRepo.save(member);
              });
      TenantContext.setTenantId("public");
    }
    tokenRepo.delete(resetToken);
  }
}
