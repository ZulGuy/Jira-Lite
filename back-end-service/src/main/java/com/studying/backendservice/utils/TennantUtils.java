package com.studying.backendservice.utils;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.services.SchemaService;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TennantUtils {

  SchemaService schemaService;

  @Autowired
  public TennantUtils(SchemaService schemaService) {
    this.schemaService = schemaService;
  }

  public void setTenant(String tenant) {
    Set<String> schemas = schemaService.getSchemas();
    if (schemas.contains(tenant)) {
      TenantContext.setTenantId(tenant);
      return;
    }
    TenantContext.setTenantId("public");
  }
}
