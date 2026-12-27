package com.studying.backendservice.controllers;

import com.studying.backendservice.dto.CommentDTO;
import com.studying.backendservice.dto.TaskDTO;
import com.studying.backendservice.services.TaskService;
import com.studying.backendservice.services.UserService;
import com.studying.backendservice.services.implementation.EmailService;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/tasks")
public class TaskController {

  private final TaskService taskService;
  private final EmailService emailService;
  private final UserService userService;

  @Autowired
  public TaskController(
      TaskService taskService, EmailService emailService, UserService userService) {
    this.taskService = taskService;
    this.emailService = emailService;
    this.userService = userService;
  }

  @PreAuthorize("@securityService.canCreateTasks(#dto.getProjectId())")
  @PostMapping
  public ResponseEntity<TaskDTO> createTask(@RequestBody TaskDTO dto) {
    int initiatorId =
        dto.getInitiatorId() == null ? userService.getCurrentUser().getId() : dto.getInitiatorId();
    dto.setInitiatorId(initiatorId);
    TaskDTO createdTask = taskService.createTask(dto);
    // Resolved here: the mail is sent on another thread, where no tenant is set.
    String recipient = userService.getUserById(createdTask.getInitiatorId()).getEmail();
    emailService.sendTaskCreatedNotification(createdTask, recipient);
    log.info("ID of created task {}", createdTask.getId());

    return ResponseEntity.ok(createdTask);
  }

  @PreAuthorize("@securityService.canAccessTask(#id, principal)")
  @GetMapping("/{id}")
  public ResponseEntity<TaskDTO> getTask(@PathVariable int id) {
    TaskDTO task = taskService.getTaskById(id);

    task.setComments(
        task.getComments().stream()
            .map(
                comment -> {
                  CommentDTO c = new CommentDTO();
                  c.setId(comment.getId());
                  c.setDescription(comment.getDescription());
                  c.setAuthorName(
                      comment.getAuthorName() != null ? comment.getAuthorName() : "Anonymous");
                  return c;
                })
            .toList());

    return ResponseEntity.ok(task);
  }

  @PreAuthorize("@securityService.isAdminOrEditorByTaskId(#id)")
  @PutMapping("/{id}")
  public ResponseEntity<TaskDTO> updateTask(@PathVariable int id, @RequestBody TaskDTO dto) {
    dto.setId(id);
    return ResponseEntity.ok(taskService.updateTask(dto));
  }

  @PreAuthorize("@securityService.isAdminOrEditorByTaskId(#id)")
  @DeleteMapping("/{id}")
  public ResponseEntity<Void> deleteTask(@PathVariable int id) {
    taskService.deleteTask(id);
    return ResponseEntity.ok().build();
  }

  @PreAuthorize("@securityService.canAccessProject(#projectId, principal)")
  @GetMapping("/project/{projectId}")
  public ResponseEntity<List<TaskDTO>> getTasksForProject(@PathVariable int projectId) {
    List<TaskDTO> tasks = taskService.getTasksForProject(projectId);
    return ResponseEntity.ok(tasks);
  }
}
