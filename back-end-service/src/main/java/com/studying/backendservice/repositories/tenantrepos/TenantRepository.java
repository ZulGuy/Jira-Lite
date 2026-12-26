package com.studying.backendservice.repositories.tenantrepos;

import com.studying.backendservice.entities.publicentities.Tenant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TenantRepository extends JpaRepository<Tenant, Integer> {
  Optional<Tenant> findByName(String name);
}
