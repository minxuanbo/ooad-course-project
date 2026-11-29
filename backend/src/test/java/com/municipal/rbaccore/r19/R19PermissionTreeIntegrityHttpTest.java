package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对权限目录和同应用的树及映射约束。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R19PermissionTreeIntegrityHttpTest extends OrganizationManagementHttpFixture {
  /** 物理外键仍允许历史跨系统父引用，查询不能丢弃损坏节点而伪造完整树。 */
  @Test
  @DisplayName("TC-R19 跨应用父引用损坏时权限树查询明确409且不泄漏外应用节点")
  void R19_PermissionTreeRejectsCrossApplicationParent() {
    String admin = token(1);
    jdbc.update("UPDATE permissions SET parent_id=999 WHERE id=1");
    try {
      ResponseEntity<JsonNode> response = call(HttpMethod.GET, PERMISSION_TREE, admin, null);
      assertEquals(409, response.getStatusCode().value());
      assertEquals("DATA_CONFLICT", response.getBody().path("code").asText());
      assertTrue(response.getBody().path("data").isNull());
    } finally {
      jdbc.update("UPDATE permissions SET parent_id=NULL WHERE id=1");
    }
  }
}
