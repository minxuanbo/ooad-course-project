package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对权限目录和同应用的树及映射约束。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R19PermissionCatalogHttpTest extends ManagementHttpFixture {
  /** 初始名称从数据库原样返回中文，客户端不能借属性更新偷偷改稳定目录名称。 */
  @Test
  @DisplayName("TC-R19 初始权限中文名称真实返回且未开放名称修改入口")
  void R19_ChineseCatalogNamesAndImmutableMetadata() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    ResponseEntity<String> response = request("GET", PERMISSIONS, admin, null);
    assertEquals(200, response.getStatusCode().value());
    JsonNode data = body(response).path("data").path("permissions");
    assertTrue(data.isArray());
    Map<String, String> expected = RbacCatalog.displayNames();
    int found = 0;
    for (JsonNode permission : data) {
      String name = expected.get(permission.path("code").asText());
      if (name != null) {
        assertEquals(name, permission.path("name").asText());
        found++;
      }
    }
    assertEquals(expected.size(), found);
    long id = jdbc.queryForObject("SELECT id FROM permissions WHERE code='rbac.login'", Long.class);
    assertEquals(
        400,
        request("PATCH", PERMISSION_ITEM + id, admin, Map.of("name", "不允许改名"))
            .getStatusCode()
            .value());
    assertEquals(
        "登录RBAC", jdbc.queryForObject("SELECT name FROM permissions WHERE id=?", String.class, id));
  }
}
