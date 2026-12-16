package com.studying.backendservice.entities.userentity;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.persistence.AttributeConverter;
import java.io.Serializable;
import java.util.Objects;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * An encoded password that never gives its value away: it can only be matched against a raw
 * password or written to the database. In JSON and logs it shows a placeholder.
 */
public final class PasswordHash implements Serializable {

  private static final String MASK = "[protected]";

  // Fixed on purpose: a caller-supplied encoder would receive the hash.
  private static final PasswordEncoder MATCHER = new BCryptPasswordEncoder();

  private final String value;

  private PasswordHash(String value) {
    this.value = Objects.requireNonNull(value);
  }

  public static PasswordHash encode(CharSequence rawPassword, PasswordEncoder encoder) {
    return new PasswordHash(encoder.encode(rawPassword));
  }

  public boolean matches(CharSequence rawPassword) {
    return MATCHER.matches(rawPassword, value);
  }

  @Override
  @JsonValue
  public String toString() {
    return MASK;
  }

  // Hibernate compares old and new values to decide whether the column changed.
  @Override
  public boolean equals(Object other) {
    return other instanceof PasswordHash hash && value.equals(hash.value);
  }

  @Override
  public int hashCode() {
    return value.hashCode();
  }

  static final class JpaConverter implements AttributeConverter<PasswordHash, String> {

    @Override
    public String convertToDatabaseColumn(PasswordHash hash) {
      return hash == null ? null : hash.value;
    }

    @Override
    public PasswordHash convertToEntityAttribute(String column) {
      return column == null ? null : new PasswordHash(column);
    }
  }
}
