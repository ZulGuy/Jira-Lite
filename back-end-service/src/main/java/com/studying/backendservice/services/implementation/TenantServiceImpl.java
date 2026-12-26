package com.studying.backendservice.services.implementation;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.TenantDTO;
import com.studying.backendservice.entities.publicentities.Tenant;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.exceptions.ConflictException;
import com.studying.backendservice.repositories.publicrepos.PublicTenantRepository;
import com.studying.backendservice.services.SchemaService;
import com.studying.backendservice.services.TenantService;
import com.studying.backendservice.utils.TenantCreationUtil;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class TenantServiceImpl implements TenantService {

  private final JdbcTemplate jdbcTemplate;
  private final PublicTenantRepository publicTenantRepository;
  private final UserServiceImpl userService;
  private final SchemaService schemaService;
  private final TenantCreationUtil tenantCreationUtil;
  private static final Pattern VALID_NAME = Pattern.compile("^[a-z][a-z0-9_]{2,29}$");

  @Autowired
  public TenantServiceImpl(
      JdbcTemplate jdbcTemplate,
      PublicTenantRepository publicTenantRepository,
      UserServiceImpl userService,
      TenantCreationUtil tenantCreationUtil,
      SchemaService schemaService) {
    this.jdbcTemplate = jdbcTemplate;
    this.publicTenantRepository = publicTenantRepository;
    this.userService = userService;
    this.tenantCreationUtil = tenantCreationUtil;
    this.schemaService = schemaService;
  }

  @Override
  public List<TenantDTO> getAllTenants() {
    return publicTenantRepository.findAll().stream()
        .filter(t -> !t.getName().equals("public"))
        .map(this::toDto)
        .toList();
  }

  @Override
  public TenantDTO getTenantByName(String name) {
    return publicTenantRepository
        .findByName(name)
        .map(this::toDto)
        .orElseThrow(() -> new EntityNotFoundException("Tenant not found: " + name));
  }

  // Creation is deliberately not one transaction. The registry row is committed first and is the
  // claim on the name (tenants.name is unique), so two simultaneous requests cannot both build
  // the schema. Until a failed creation finishes rolling back, other requests can briefly see a
  // half-built tenant. The schema list cache is invalidated at the end in every case.
  //
  // Known limitation: the rollback drops the schema by name. If this tenant is deleted while it is
  // still being built and another request claims the same name in the meantime, the rollback
  // would drop that new schema. This needs three overlapping requests, so it is accepted instead
  // of adding locking.
  @Override
  public TenantDTO createTenant(String name, int adminId) throws AccessDeniedException {
    if (!userService.getPublicCurrentUser().getTenant().equals("public")
        && userService.getPublicCurrentUser().getTenant() != null) {
      throw new AccessDeniedException("You are not allowed to create tenant");
    }
    validateName(name);

    TenantDTO tenantDTO;
    try {
      tenantDTO = tenantCreationUtil.savePublicMetadata(name, adminId);
    } catch (DataIntegrityViolationException e) {
      if (publicTenantRepository.findByName(name).isPresent()) {
        throw new ConflictException("Tenant name '" + name + "' already exists");
      }
      throw e;
    }
    try {
      jdbcTemplate.execute("CREATE SCHEMA " + name); // fails if it already exists
    } catch (DataAccessException e) {
      releaseName(tenantDTO, adminId, name, e);
      if (e.getCause() instanceof SQLException se && "42P06".equals(se.getSQLState())) {
        throw new ConflictException("Schema '" + name + "' already exists");
      }
      throw e;
    }
    try {
      createSchema(name);
      User admin = userService.getPublicUser(adminId);
      TenantContext.setTenantId(name);
      tenantCreationUtil.copyUserToTenant(admin);
    } catch (Exception e) {
      TenantContext.setTenantId("public");
      rollBackCreation(tenantDTO, adminId, name, e);
      throw new RuntimeException("Failed to create tenant " + name, e);
    } finally {
      TenantContext.setTenantId("public");
      schemaService.invalidate();
    }
    return tenantDTO;
  }

  public void createSchema(String name) {
    List<String> statements = loadDdl(name);
    try {
      for (String sql : statements) {
        jdbcTemplate.execute(sql);
      }
    } catch (Exception e) {
      throw new RuntimeException("Failed to create tenant schema: " + name, e);
    }
  }

  private void validateName(String name) {
    if (name == null || !VALID_NAME.matcher(name).matches()) {
      throw new IllegalArgumentException(
          "Invalid tenant name: '"
              + name
              + "'. Use 3-30 lowercase letters, digits, or underscores.");
    }

    if (name.equals("public") || name.startsWith("pg_")) {
      throw new IllegalArgumentException("Tenant name '" + name + "' is reserved.");
    }

    if (publicTenantRepository.findByName(name).isPresent()) {
      throw new ConflictException("Tenant name '" + name + "' already exists.");
    }
    Integer exists =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM information_schema.schemata WHERE schema_name = ?",
            Integer.class,
            name);
    if (exists != null && exists > 0) {
      throw new ConflictException("Tenant name '" + name + "' is reserved.");
    }
  }

  private List<String> loadDdl(String schema) {
    try {
      ClassPathResource resource = new ClassPathResource("db/tenant-template.sql");
      String sql = resource.getContentAsString(StandardCharsets.UTF_8).replace("{schema}", schema);
      return Arrays.stream(sql.split(";")).map(String::trim).filter(s -> !s.isBlank()).toList();
    } catch (Exception e) {
      throw new RuntimeException("Cannot load tenant DDL template", e);
    }
  }

  @Override
  @Transactional
  public void deleteTenant(int id) {
    Tenant tenant =
        publicTenantRepository
            .findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
    // Both deletes share this transaction: the invitations reference the tenant row.
    jdbcTemplate.update("DELETE FROM public.invitation_token WHERE tenant = ?", tenant.getName());
    jdbcTemplate.update("DELETE FROM public.tenants WHERE id = ?", id);
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + tenant.getName() + " CASCADE");
    schemaService.invalidate();
  }

  @Override
  public TenantDTO toDto(Tenant tenant) {
    TenantDTO dto = new TenantDTO();
    dto.setId(tenant.getId());
    dto.setName(tenant.getName());
    dto.setAdminId(tenant.getAdminId() == null ? 0 : tenant.getAdminId());
    dto.setStatus(tenant.isEnabled());
    return dto;
  }

  private void rollBackCreation(TenantDTO dto, int adminId, String name, Exception cause) {
    dropOwnSchema(name, cause);
    releaseName(dto, adminId, name, cause);
  }

  private void dropOwnSchema(String name, Exception cause) {
    try {
      jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + name + " CASCADE");
    } catch (Exception e) {
      log.error("Cannot drop schema of the failed tenant {}", name, e);
      cause.addSuppressed(e);
    }
  }

  private void releaseName(TenantDTO dto, int adminId, String name, Exception cause) {
    try {
      tenantCreationUtil.compensation(dto, adminId);
    } catch (Exception e) {
      log.error("Cannot release tenant {} in the registry", name, e);
      cause.addSuppressed(e);
    }
  }
}
