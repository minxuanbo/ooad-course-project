package com.municipal.rbaccore.r47;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** 从实际装配的 MVC 映射核对管理端及外部身份路径。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "app.identity.enabled=true"
    })
@ActiveProfiles("core-http-test")
class R47FunctionalRoutesTest {
  /** 方法或路径发生偏差时显示两组完整操作。 */
  @Test
  @DisplayName("TC-R47 函数式应用实际开放的操作与 OpenAPI 完全一致")
  void R47_routes(
      @Autowired
      @Qualifier("requestMappingHandlerMapping")
      RequestMappingHandlerMapping mappings) throws IOException {
    JsonNode paths = new ObjectMapper().readTree(
        TestProjectPaths.repository().resolve("api/openapi.json").toFile()).required("paths");
    Set<String> expected = new TreeSet<>();
    paths.properties().forEach(path -> path.getValue().properties().forEach(operation -> {
      String method = operation.getKey();
      if (Set.of("get", "post", "put", "delete", "patch").contains(method)) {
        expected.add(method.toUpperCase(java.util.Locale.ROOT) + " " + path.getKey());
      }
    }));
    Set<String> actual = new TreeSet<>();
    mappings.getHandlerMethods().forEach((mapping, handler) -> {
      if (handler.getBeanType().getPackageName().startsWith("com.municipal.rbaccore.api")) {
        mapping.getPatternValues().forEach(path ->
            mapping.getMethodsCondition().getMethods().forEach(method ->
                actual.add(method.name() + " " + path)));
      }
    });
    assertEquals(61, expected.size());
    assertEquals(expected, actual);
  }
}
