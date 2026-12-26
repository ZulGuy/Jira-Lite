package com.studying.backendservice.controllers;

import com.studying.backendservice.dto.TenantDTO;
import com.studying.backendservice.services.TenantService;
import com.studying.backendservice.services.UserService;
import java.nio.file.AccessDeniedException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

  private final TenantService tenantService;
  private final UserService userService;

  @Autowired
  public TenantController(TenantService tenantService, UserService userService) {
    this.tenantService = tenantService;
    this.userService = userService;
  }

  @GetMapping
  @PreAuthorize("@securityService.haveAdminAccess(principal)")
  public ResponseEntity<List<TenantDTO>> getAllTenants() {
    return new ResponseEntity<>(tenantService.getAllTenants(), HttpStatus.OK);
  }

  @PostMapping
  public ResponseEntity<TenantDTO> createTenant(@RequestParam String name) {
    try {
      TenantDTO tenantDTO = tenantService.createTenant(name, userService.getCurrentUser().getId());
      return new ResponseEntity<>(tenantDTO, HttpStatus.CREATED);
    } catch (AccessDeniedException e) {
      return new ResponseEntity<>(HttpStatus.FORBIDDEN);
    }
  }

  @GetMapping("/{name}")
  public ResponseEntity<TenantDTO> getTenantByName(@PathVariable String name) {
    return new ResponseEntity<>(tenantService.getTenantByName(name), HttpStatus.OK);
  }

  @PreAuthorize("@securityService.canDeleteTenant(#id, principal)")
  @DeleteMapping("/{id}")
  public ResponseEntity<Void> deleteTenant(@PathVariable int id) {
    tenantService.deleteTenant(id);
    return new ResponseEntity<>(HttpStatus.OK);
  }
}
