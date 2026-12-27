package com.studying.backendservice.services.implementation;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.UserDTO;
import com.studying.backendservice.entities.publicentities.Tenant;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.repositories.publicrepos.PublicTenantRepository;
import com.studying.backendservice.repositories.tenantrepos.CommentRepository;
import com.studying.backendservice.repositories.tenantrepos.ProjectUserRepository;
import com.studying.backendservice.repositories.tenantrepos.TaskRepository;
import com.studying.backendservice.services.UserService;
import com.studying.backendservice.utils.ProjectRole;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

@Service("securityService")
public class SecurityService {

  private final ProjectUserRepository projectUserRepository;
  private final TaskRepository taskRepository;
  private final UserService userService;
  private final CommentRepository commentRepository;
  private final PublicTenantRepository publicTenantRepository;

  public SecurityService(
      ProjectUserRepository projectUserRepository,
      TaskRepository taskRepository,
      UserService userService,
      CommentRepository commentRepository,
      PublicTenantRepository publicTenantRepository) {
    this.projectUserRepository = projectUserRepository;
    this.taskRepository = taskRepository;
    this.userService = userService;
    this.commentRepository = commentRepository;
    this.publicTenantRepository = publicTenantRepository;
  }

  public boolean haveAdminAccess(User principal) {
    return principal.getRole().name().equals("ROLE_ADMIN");
  }

  // The public schema holds the accounts of every tenant, so its users must not be browsable.
  public boolean isTenantContext() {
    String tenant = TenantContext.getTenantId();
    return tenant != null && !tenant.equals("public");
  }

  // ROLE_ADMIN is granted per tenant, so it only counts inside the tenant being deleted.
  public boolean canDeleteTenant(int tenantId, User principal) {
    return haveAdminAccess(principal)
        && publicTenantRepository
            .findById(tenantId)
            .map(Tenant::getName)
            .filter(name -> !name.equals("public"))
            .map(name -> name.equals(TenantContext.getTenantId()))
            .orElse(false);
  }

  public boolean canManageProject(int projectId, User principal) {
    // 1. System administrator (User.getRole() == ADMIN)
    if (principal.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    // 2. Project role ADMIN
    return projectUserRepository
        .findByProjectIdAndUserId(projectId, principal.getId())
        .map(pu -> pu.getRoles().contains(ProjectRole.ADMIN))
        .orElse(false);
  }

  public boolean canManageProjectOverload(int id, User principal) {
    // 1. System administrator (User.getRole() == ADMIN)
    if (principal.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    // 2. Project role ADMIN
    return projectUserRepository
        .findByProjectIdAndUserId(id, principal.getId())
        .map(pu -> pu.getRoles().contains(ProjectRole.ADMIN))
        .orElse(false);
  }

  public boolean canAccessProject(int projectId, User principal) {
    // 1. System administrator (User.getRole() == ADMIN)
    if (principal.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    // 2. Project role ADMIN
    return projectUserRepository
        .findByProjectIdAndUserId(projectId, principal.getId())
        .map(
            pu ->
                pu.getRoles().contains(ProjectRole.ADMIN)
                    || pu.getRoles().contains(ProjectRole.EDITOR)
                    || pu.getRoles().contains(ProjectRole.VIEWER))
        .orElse(false);
  }

  @Transactional
  public boolean isAdminOrEditorByCommentId(int commentId) {
    UserDTO user = userService.getCurrentUser();
    if (user == null) {
      return false;
    }

    if (user.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    return commentRepository
        .findById(commentId)
        .map(comment -> comment.getTask().getProject().getId())
        .flatMap(
            projectId -> projectUserRepository.findByProjectIdAndUserId(projectId, user.getId()))
        .map(
            pu ->
                pu.getRoles().contains(ProjectRole.ADMIN)
                    || pu.getRoles().contains(ProjectRole.EDITOR))
        .orElse(false);
  }

  @Transactional
  public boolean isAdminOrEditorByTaskId(int taskId) {
    UserDTO user = userService.getCurrentUser();
    if (user == null) {
      return false;
    }

    if (user.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    return taskRepository
        .findById(taskId)
        .flatMap(
            task ->
                projectUserRepository.findByProjectIdAndUserId(
                    task.getProject().getId(), user.getId()))
        .map(
            pu ->
                pu.getRoles().contains(ProjectRole.ADMIN)
                    || pu.getRoles().contains(ProjectRole.EDITOR))
        .orElse(false);
  }

  @Transactional
  public boolean canCreateTasks(int projectId) {
    UserDTO user = userService.getCurrentUser();
    if (user == null) {
      return false;
    }

    if (user.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    return projectUserRepository
        .findByProjectIdAndUserId(projectId, user.getId())
        .map(
            pu ->
                pu.getRoles().contains(ProjectRole.ADMIN)
                    || pu.getRoles().contains(ProjectRole.EDITOR))
        .orElse(false);
  }

  @Transactional
  public boolean canAccessTask(int taskId, User principal) {
    // 1. System administrator (User.getRole() == ADMIN)
    if (principal.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    int projectId =
        taskRepository
            .findById(taskId)
            .orElseThrow(() -> new EntityNotFoundException("Task not found"))
            .getProject()
            .getId();

    // 2. Project role ADMIN
    return projectUserRepository
        .findByProjectIdAndUserId(projectId, principal.getId())
        .map(
            pu ->
                pu.getRoles().contains(ProjectRole.ADMIN)
                    || pu.getRoles().contains(ProjectRole.EDITOR)
                    || pu.getRoles().contains(ProjectRole.VIEWER))
        .orElse(false);
  }

  @Transactional
  public boolean canAccessComment(int commentId, User principal) {
    // 1. System administrator (User.getRole() == ADMIN)
    if (principal.getRole().name().equals("ROLE_ADMIN")) {
      return true;
    }

    int projectId =
        commentRepository
            .findById(commentId)
            .orElseThrow(() -> new EntityNotFoundException("Comment not found"))
            .getTask()
            .getProject()
            .getId();

    // 2. Project role ADMIN
    return projectUserRepository
        .findByProjectIdAndUserId(projectId, principal.getId())
        .map(
            pu ->
                pu.getRoles().contains(ProjectRole.ADMIN)
                    || pu.getRoles().contains(ProjectRole.EDITOR)
                    || pu.getRoles().contains(ProjectRole.VIEWER))
        .orElse(false);
  }
}
