package com.studying.backendservice.services.implementation;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.UserDTO;
import com.studying.backendservice.entities.userentity.PasswordHash;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.exceptions.ConflictException;
import com.studying.backendservice.repositories.publicrepos.PublicUserRepository;
import com.studying.backendservice.repositories.tenantrepos.UserRepository;
import com.studying.backendservice.services.UserService;
import com.studying.backendservice.utils.Role;
import jakarta.persistence.EntityNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserServiceImpl implements UserService {

  private final UserRepository userRepository;
  private final PublicUserRepository publicUserRepository;
  private final PasswordEncoder encoder;

  @Autowired
  public UserServiceImpl(
      UserRepository userRepository,
      PasswordEncoder encoder,
      PublicUserRepository publicUserRepository) {
    this.userRepository = userRepository;
    this.encoder = encoder;
    this.publicUserRepository = publicUserRepository;
  }

  @Override
  public List<UserDTO> searchUsers(String query) {
    return userRepository
        .findByUsernameContainingIgnoreCase(query)
        .orElseThrow(() -> new UsernameNotFoundException("User not found"))
        .stream()
        .map(this::toDto)
        .collect(Collectors.toList());
  }

  @Override
  public UserDTO getUserById(int id) {
    return userRepository
        .findById(id)
        .map(this::toDto)
        .orElseThrow(() -> new EntityNotFoundException("User not found: " + id));
  }

  @Override
  public List<UserDTO> getAllUsers() {
    return userRepository.findAll().stream().map(this::toDto).collect(Collectors.toList());
  }

  @Override
  public void delete(int id) {
    userRepository.deleteById(id);
  }

  @Override
  public Optional<UserDTO> findByUsername(String username) {
    return userRepository.findByUsername(username).map(this::toDto);
  }

  // Only the role and the active flag may change. The tenant goes into the JWT, and the login name
  // is duplicated in the public registry, so changing either here would break or bypass login.
  @Override
  @Transactional
  public void update(int id, UserDTO user) {
    User updatedUser = findUser(id);
    updatedUser.setEnabled(user.isActive());
    updatedUser.setRole(user.getRole());
    userRepository.save(updatedUser);
  }

  @Override
  @Transactional
  public void assignTenant(int id, String tenant) {
    User user = findUser(id);
    user.setTenant(tenant);
    userRepository.save(user);
  }

  @Override
  public void copyToCurrentSchema(User source, Role role) {
    userRepository.save(source.copyWithRole(role));
  }

  private User findUser(int id) {
    return userRepository
        .findById(id)
        .orElseThrow(() -> new EntityNotFoundException("User not found: " + id));
  }

  @Override
  @Transactional(readOnly = true)
  public UserDTO getCurrentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    String username = authentication.getName();
    return userRepository
        .findByUsername(username)
        .map(this::toDto)
        .orElseThrow(() -> new UsernameNotFoundException("User not found"));
  }

  @Override
  public void register(String email, String username, String rawPassword, String tenant) {
    User user =
        new User(
            email, PasswordHash.encode(rawPassword, encoder), username, tenant, Role.ROLE_USER);
    user.setEnabled(true);
    userRepository.save(user);
  }

  @Override
  public UserDTO toDto(User user) {
    return new UserDTO(
        user.getId(),
        user.getUsername(),
        user.getEmail(),
        user.isEnabled(),
        user.getRole(),
        user.getTenant());
  }

  @Transactional
  public UserDTO toggleActive(int id) {
    User user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new UsernameNotFoundException("User not found: " + id));
    user.setEnabled(!user.isEnabled());
    userRepository.save(user);
    return toDto(user);
  }

  public User getPublicUser(int id) {
    return publicUserRepository
        .findById(id)
        .orElseThrow(() -> new EntityNotFoundException("User not found: " + id));
  }

  @Transactional(readOnly = true)
  public UserDTO getPublicCurrentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    String username = authentication.getName();
    return publicUserRepository
        .findByUsername(username)
        .map(this::toDto)
        .orElseThrow(() -> new UsernameNotFoundException("User not found"));
  }

  @Override
  public void joinByInvitation(String email, String password, String tenant) {
    TenantContext.setTenantId("public");
    User existing = userRepository.findByEmail(email).orElse(null);
    if (existing != null && !existing.getTenant().equals("public")) {
      throw new ConflictException("A user with this email is already registered");
    } else if (existing != null && !existing.matchesPassword(password)) {
      throw new ConflictException("Wrong password for the existing account");
    } else if (existing != null) {
      existing.setTenant(tenant);
      TenantContext.setTenantId(tenant);
      copyToCurrentSchema(existing, Role.ROLE_USER);
      try {
        TenantContext.setTenantId("public");
        userRepository.save(existing);
      } catch (RuntimeException e) {
        TenantContext.setTenantId(tenant);
        userRepository.findByEmail(email).ifPresent(userRepository::delete);
        TenantContext.setTenantId("public");
        throw e;
      }
    } else {
      TenantContext.setTenantId(tenant);
      register(email, email, password, tenant);
      try {
        TenantContext.setTenantId("public");
        register(email, email, password, tenant);
      } catch (RuntimeException e) {
        TenantContext.setTenantId(tenant);
        userRepository.findByEmail(email).ifPresent(userRepository::delete);
        TenantContext.setTenantId("public");
        throw e;
      }
    }
  }
}
