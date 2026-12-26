package com.studying.backendservice.services;

import com.studying.backendservice.dto.TenantDTO;
import com.studying.backendservice.entities.publicentities.Tenant;
import java.nio.file.AccessDeniedException;
import java.util.List;

public interface TenantService {

  List<TenantDTO> getAllTenants();

  TenantDTO getTenantByName(String name);

  TenantDTO createTenant(String name, int adminId) throws AccessDeniedException;

  void deleteTenant(int id);

  TenantDTO toDto(Tenant tenant);
}
