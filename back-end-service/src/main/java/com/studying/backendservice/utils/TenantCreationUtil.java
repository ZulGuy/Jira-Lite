package com.studying.backendservice.utils;

import com.studying.backendservice.dto.TenantDTO;
import com.studying.backendservice.entities.publicentities.Tenant;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.repositories.publicrepos.PublicTenantRepository;
import com.studying.backendservice.services.UserService;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TenantCreationUtil {

  private final PublicTenantRepository publicTenantRepository;
  private final UserService userService;

  @Autowired
  public TenantCreationUtil(
      PublicTenantRepository publicTenantRepository, UserService userService) {
    this.publicTenantRepository = publicTenantRepository;
    this.userService = userService;
  }

  @Transactional
  public TenantDTO savePublicMetadata(String name, int adminId) {
    Tenant tenant = new Tenant(name, adminId);
    TenantDTO tenantDTO = toDto(publicTenantRepository.save(tenant));
    userService.assignTenant(adminId, name);
    return tenantDTO;
  }

  @Transactional
  public void copyUserToTenant(User admin) {
    userService.copyToCurrentSchema(admin, Role.ROLE_ADMIN);
  }

  @Transactional
  public void compensation(TenantDTO tenantDTO, int adminId) {
    userService.assignTenant(adminId, "public");
    publicTenantRepository.deleteById(tenantDTO.getId());
  }

  public TenantDTO toDto(Tenant tenant) {
    TenantDTO dto = new TenantDTO();
    dto.setId(tenant.getId());
    dto.setName(tenant.getName());
    dto.setAdminId(tenant.getAdminId());
    dto.setStatus(tenant.isEnabled());
    return dto;
  }
}
