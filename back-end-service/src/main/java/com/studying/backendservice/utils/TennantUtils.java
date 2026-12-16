package com.studying.backendservice.utils;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.services.SchemaService;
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
    for (String schema : schemaService.getSchemas()) {
      if (tenant.equals(schema)
          && !(tenant.equals("pg_catalog")
              || tenant.equals("information_schema")
              || tenant.equals("pg_toast"))) {
        TenantContext.setTenantId(tenant);
        return;
      }
    }
    TenantContext.setTenantId("public");
  }
}
