package com.municipal.rbaccore.r17;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 验证资源目录返回当前已登记的应用。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R17ResourceContractTest extends ResourceContractFixture {
  /** 初始化的应用目录可用于选择当前资源维护的目标。 */
  @Test
  @DisplayName("TC-R17 系统目录返回已登记的初始 RBAC 应用")
  void R17_ReadsRegisteredApplication() throws Exception {
    String token = token("t07-admin");
    ResponseEntity<String> response = request("GET", SYSTEMS, token, null);
    assertEquals(200, response.getStatusCode().value());
    JsonNode data = data(response);
    assertEquals(1, data.size());
    assertEquals(systemId, data.get(0).get("id").asLong());
    assertEquals("rbac", data.get(0).get("code").asText());
  }
}
