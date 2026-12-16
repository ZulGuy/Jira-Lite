package com.studying.backendservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The compiler cannot restrict who calls the password operations of User, so this test does. Adding
 * a file to the list means deciding that it takes part in login, registration or authentication.
 */
class PasswordUsageTests {

  private static final Set<String> ALLOWED =
      Set.of(
          "User.java",
          "PasswordHash.java",
          "PasswordHashAuthenticationProvider.java",
          "UserServiceImpl.java",
          "PasswordResetService.java");

  private static final Pattern PASSWORD_OPERATION =
      Pattern.compile("\\bPasswordHash\\b|matchesPassword|copyWithRole|\\.setPassword\\(");

  @Test
  void onlyAuthenticationCodeUsesPasswordOperations() throws IOException {
    try (Stream<Path> sources = Files.walk(Path.of("src/main/java"))) {
      assertThat(
              sources
                  .filter(path -> path.toString().endsWith(".java"))
                  .filter(this::usesPasswordOperation)
                  .map(path -> path.getFileName().toString()))
          .isNotEmpty()
          .isSubsetOf(ALLOWED);
    }
  }

  private boolean usesPasswordOperation(Path source) {
    try {
      return PASSWORD_OPERATION.matcher(Files.readString(source)).find();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
