package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 验证API资源列表的筛选和分页契约。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R12ResourceContractTest extends ResourceContractFixture {
  /** API 支持以规范化的方法名或字面路径查询。 */
  @Test
  @DisplayName("TC-R12 API 列表按方法及字面路径筛选")
  void R12_FiltersApisByMethodAndPath() throws Exception {
    String token = token("t07-admin");
    JsonNode first = data(request("GET", APIS + "?size=1&q=GET", token, null));
    assertEquals("GET", first.path("items").get(0).path("method").asText());
    assertTrue(first.path("items").get(0).has("path"));
    assertEquals(
        apiIds.keySet().stream().filter(route -> route.method().equals("GET")).count(),
        data(request("GET", APIS + "?q=gEt", token, null)).get("total").asLong());
    assertEquals(
        apiIds.keySet().stream().filter(route -> route.method().equals("GET")).count(),
        data(request(
                "GET", APIS + "?q=" + "%20".repeat(60) + "gEt" + "%20".repeat(60), token, null))
            .get("total")
            .asLong());
    assertEquals(0, data(request("GET", APIS + "?q=%25", token, null)).get("total").asLong());
  }
}
