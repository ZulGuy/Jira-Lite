package com.studying.backendservice.entities;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studying.backendservice.entities.userentity.PasswordHash;
import com.studying.backendservice.entities.userentity.User;
import com.studying.backendservice.utils.Role;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class PasswordHashTests {

  private final PasswordHash hash = PasswordHash.encode("secret", new BCryptPasswordEncoder());

  @Test
  void isMaskedInTextAndInAnyJson() throws JsonProcessingException {
    assertThat(hash.toString()).isEqualTo("[protected]");
    assertThat(new ObjectMapper().writeValueAsString(Map.of("leak", hash)))
        .isEqualTo("{\"leak\":\"[protected]\"}");
  }

  @Test
  void offersNoPublicWayToReadItsValue() {
    assertThat(
            Arrays.stream(PasswordHash.class.getMethods())
                .filter(method -> method.getReturnType() == String.class)
                .map(Method::getName))
        .containsExactly("toString");
    assertThat(PasswordHash.class.getFields()).isEmpty();
  }

  @Test
  void userOffersNoPublicRouteToTheHash() throws Exception {
    User user = new User("a@a.io", hash, "a@a.io", "public", Role.ROLE_USER);
    List<Method> calls =
        Arrays.stream(User.class.getMethods())
            .filter(method -> method.getParameterCount() == 0)
            .filter(method -> method.getDeclaringClass() != Object.class)
            .toList();

    // Twice, in case one call unlocks what another returns.
    for (int pass = 0; pass < 2; pass++) {
      for (Method method : calls) {
        Object result = method.invoke(user);
        assertThat(String.valueOf(result)).as(method.getName()).doesNotContain("$2a$");
        assertThat(result instanceof PasswordHash).as(method.getName()).isFalse();
      }
    }
  }

  @Test
  void freshlyBuiltUserHandsOutNoPassword() {
    User user = new User("a@a.io", hash, "a@a.io", "public", Role.ROLE_USER);

    assertThat(user.getPassword()).isNull();
    assertThat(user.matchesPassword("secret")).isTrue();
    assertThat(user.matchesPassword("wrong")).isFalse();
  }
}
