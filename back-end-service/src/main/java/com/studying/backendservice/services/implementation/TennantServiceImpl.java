package com.studying.backendservice.services.implementation;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.dto.TennantDTO;
import com.studying.backendservice.entities.publicentities.Tennant;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.exceptions.ConflictException;
import com.studying.backendservice.repositories.publicrepos.PublicTennantRepository;
import com.studying.backendservice.services.SchemaService;
import com.studying.backendservice.services.TennantService;
import com.studying.backendservice.utils.TennantCreationUtil;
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
public class TennantServiceImpl implements TennantService {

  private final JdbcTemplate jdbcTemplate;
  private final PublicTennantRepository publicTennantRepository;
  private final UserServiceImpl userService;
  private final SchemaService schemaService;
  private final TennantCreationUtil tennantCreationUtil;
  private static final Pattern VALID_NAME = Pattern.compile("^[a-z][a-z0-9_]{2,29}$");

  @Autowired
  public TennantServiceImpl(
      JdbcTemplate jdbcTemplate,
      PublicTennantRepository publicTennantRepository,
      UserServiceImpl userService,
      TennantCreationUtil tennantCreationUtil,
      SchemaService schemaService) {
    this.jdbcTemplate = jdbcTemplate;
    this.publicTennantRepository = publicTennantRepository;
    this.userService = userService;
    this.tennantCreationUtil = tennantCreationUtil;
    this.schemaService = schemaService;
  }

  @Override
  public List<TennantDTO> getAllTennants() {
    return publicTennantRepository.findAll().stream()
        .filter(t -> !t.getName().equals("public"))
        .map(this::toDto)
        .toList();
  }

  @Override
  public TennantDTO getTennantByName(String name) {
    return publicTennantRepository
        .findByName(name)
        .map(this::toDto)
        .orElseThrow(() -> new EntityNotFoundException("Tenant not found: " + name));
  }

  // Creation is deliberately not one transaction. The registry row is committed first and is the
  // claim on the name (tennants.name is unique), so two simultaneous requests cannot both build
  // the schema. Until a failed creation finishes rolling back, other requests can briefly see a
  // half-built tenant. The schema list cache is invalidated at the end in every case.
  //
  // Known limitation: the rollback drops the schema by name. If this tenant is deleted while it is
  // still being built and another request claims the same name in the meantime, the rollback
  // would drop that new schema. This needs three overlapping requests, so it is accepted instead
  // of adding locking.
  @Override
  public TennantDTO createTennant(String name, int adminId) throws AccessDeniedException {
    if (!userService.getPublicCurrentUser().getTennant().equals("public")
        && userService.getPublicCurrentUser().getTennant() != null) {
      throw new AccessDeniedException("You are not allowed to create tenant");
    }
    validateName(name);

    TennantDTO tennantDTO;
    try {
      tennantDTO = tennantCreationUtil.savePublicMetadata(name, adminId);
    } catch (DataIntegrityViolationException e) {
      if (publicTennantRepository.findByName(name).isPresent()) {
        throw new ConflictException("Tenant name '" + name + "' already exists");
      }
      throw e;
    }
    try {
      jdbcTemplate.execute("CREATE SCHEMA " + name); // fails if it already exists
    } catch (DataAccessException e) {
      releaseName(tennantDTO, adminId, name, e);
      if (e.getCause() instanceof SQLException se && "42P06".equals(se.getSQLState())) {
        throw new ConflictException("Schema '" + name + "' already exists");
      }
      throw e;
    }
    try {
      createSchema(name);
      User admin = userService.getPublicUser(adminId);
      TenantContext.setTenantId(name);
      tennantCreationUtil.copyUserToTenant(admin);
    } catch (Exception e) {
      TenantContext.setTenantId("public");
      rollBackCreation(tennantDTO, adminId, name, e);
      throw new RuntimeException("Failed to create tenant " + name, e);
    } finally {
      TenantContext.setTenantId("public");
      schemaService.invalidate();
    }
    return tennantDTO;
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

    if (publicTennantRepository.findByName(name).isPresent()) {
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
  public void deleteTennant(int id) {
    Tennant tennant =
        publicTennantRepository
            .findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
    // Both deletes share this transaction: the invitations reference the tenant row.
    jdbcTemplate.update("DELETE FROM public.invitation_token WHERE tennant = ?", tennant.getName());
    jdbcTemplate.update("DELETE FROM public.tennants WHERE id = ?", id);
    jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + tennant.getName() + " CASCADE");
    schemaService.invalidate();
  }

  @Override
  public TennantDTO toDto(Tennant tennant) {
    TennantDTO dto = new TennantDTO();
    dto.setId(tennant.getId());
    dto.setName(tennant.getName());
    dto.setAdminId(tennant.getAdminId() == null ? 0 : tennant.getAdminId());
    dto.setStatus(tennant.isEnabled());
    return dto;
  }

  private void rollBackCreation(TennantDTO dto, int adminId, String name, Exception cause) {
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

  private void releaseName(TennantDTO dto, int adminId, String name, Exception cause) {
    try {
      tennantCreationUtil.compensation(dto, adminId);
    } catch (Exception e) {
      log.error("Cannot release tenant {} in the registry", name, e);
      cause.addSuppressed(e);
    }
  }
}
