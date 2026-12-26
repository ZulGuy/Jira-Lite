package com.studying.backendservice.services;

import com.studying.backendservice.dto.UserDTO;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.utils.Role;
import java.util.List;
import java.util.Optional;

public interface UserService {

  List<UserDTO> searchUsers(String query);

  UserDTO getUserById(int id);

  Optional<UserDTO> findByUsername(String username);

  List<UserDTO> getAllUsers();

  void delete(int id);

  void update(int id, UserDTO user);

  void assignTenant(int id, String tenant);

  UserDTO toDto(User user);

  UserDTO getCurrentUser();

  void register(String email, String username, String rawPassword, String tenant);

  void copyToCurrentSchema(User source, Role role);

  UserDTO toggleActive(int id);

  void joinByInvitation(String email, String password, String tenant);
}
