package com.studying.backendservice.multitenancy;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;
import org.springframework.util.ClassUtils;

/** Guards every DTO and entity, including ones added later, against serializing a password. */
class PasswordSerializationTests {

  private static final String BASE = "com.studying.backendservice.";

  @Test
  void userDtoHasNoPasswordAtAll() throws ClassNotFoundException {
    Class<?> userDto = Class.forName(BASE + "dto.UserDTO");

    assertThat(Arrays.stream(userDto.getDeclaredFields()).map(field -> field.getName()))
        .doesNotContain("password");
    assertThat(Arrays.stream(userDto.getMethods()).map(method -> method.getName()))
        .doesNotContain("getPassword");
  }

  @Test
  void noDtoOrEntityWritesAPasswordToJson() {
    ObjectMapper mapper = new ObjectMapper();
    List<String> leaks = new ArrayList<>();
    for (Class<?> type : typesIn(BASE + "dto", BASE + "entities")) {
      mapper
          .getSerializationConfig()
          .introspect(mapper.constructType(type))
          .findProperties()
          .stream()
          .filter(BeanPropertyDefinition::couldSerialize)
          .map(BeanPropertyDefinition::getName)
          .filter(name -> name.toLowerCase(Locale.ROOT).contains("password"))
          .forEach(name -> leaks.add(type.getSimpleName() + "." + name));
    }

    assertThat(leaks).isEmpty();
  }

  private List<Class<?>> typesIn(String... packages) {
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new RegexPatternTypeFilter(java.util.regex.Pattern.compile(".*")));
    List<Class<?>> types =
        Arrays.stream(packages)
            .flatMap(name -> scanner.findCandidateComponents(name).stream())
            .map(BeanDefinition::getBeanClassName)
            .<Class<?>>map(name -> ClassUtils.resolveClassName(name, getClass().getClassLoader()))
            .toList();
    assertThat(types).isNotEmpty();
    return types;
  }
}
