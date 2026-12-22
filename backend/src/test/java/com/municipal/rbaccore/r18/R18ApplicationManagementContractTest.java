package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationManagementContractFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 验证应用登记、改名与启停的管理契约。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R18ApplicationManagementContractTest extends ApplicationManagementContractFixture {
  /** 显式传两个一致字段时应停用，管理端允许仅改名。 */
  @Test
  @DisplayName("TC-R18 一致的启停字段可保存，管理端改名保留原启用状态")
  void R18_acceptsConsistentStatusPair() {
    String admin = token(1);
    JsonNode result = call(HttpMethod.PATCH, SYSTEMS + "/2", admin,
        Map.of("connectionStatus", "PENDING", "enabled", false)).getBody();
    assertEquals("OK", result.path("code").asText());
    assertEquals("PENDING", result.at("/data/connectionStatus").asText());
    JsonNode renamed = call(HttpMethod.PATCH, SYSTEMS + "/1", admin,
        Map.of("name", "权限中心")).getBody();
    assertEquals("权限中心", renamed.at("/data/name").asText());
    assertTrue(renamed.at("/data/enabled").asBoolean());
  }
  /** 登记默认停用，目录修改保留编号，配置不足时启用整体失败。 */
  @Test
  @DisplayName("TC-R18 新增第三个系统默认停用，配置缺失时拒绝启用")
  void R18_CreateReviseRemoveAndRestore() {
    String admin = token(1);
    ResponseEntity<JsonNode> created =
        call(HttpMethod.POST, SYSTEMS, admin, Map.of("code", "third-system", "name", "第三个系统"));
    assertEquals(201, created.getStatusCode().value(), String.valueOf(created.getBody()));
    JsonNode system = created.getBody().path("data");
    long id = system.path("id").asLong();
    assertTrue(id > 0);
    assertEquals("PENDING", system.path("connectionStatus").asText());
    assertFalse(system.path("enabled").asBoolean());
    assertEquals(3, call(HttpMethod.GET, SYSTEMS, admin, null).getBody().path("data").size());
    assertEquals(
        200,
        call(
                HttpMethod.PATCH,
                SYSTEMS + "/" + id,
                admin,
                Map.of("name", "第三系统改名"))
            .getStatusCode()
            .value());
    assertEquals(
        200, call(HttpMethod.DELETE, SYSTEMS + "/" + id, admin, null).getStatusCode().value());
    assertFalse(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=?", Boolean.class, id));
    ResponseEntity<JsonNode> rejected =
        call(HttpMethod.PATCH, SYSTEMS + "/" + id, admin, Map.of("enabled", true, "name", "不应保存"));
    assertEquals(400, rejected.getStatusCode().value());
    assertEquals("ONBOARDING_INVALID", rejected.getBody().path("code").asText());
    assertEquals(
        "第三系统改名", jdbc.queryForObject("SELECT name FROM systems WHERE id=?", String.class, id));
    assertFalse(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=?", Boolean.class, id));
    assertEquals(
        "PENDING",
        jdbc.queryForObject("SELECT connection_status FROM systems WHERE id=?", String.class, id));
    assertEquals(
        0,
        jdbc.queryForObject("SELECT COUNT(*) FROM permissions WHERE system_id=?", Integer.class, id));
    assertEquals(
        0,
        jdbc.queryForObject("SELECT COUNT(*) FROM api_resources WHERE system_id=?", Integer.class, id));
  }

  /** 独立API和可信根都不可被界面输入代替。 */
  @Test
  @DisplayName("TC-R18 未授予应用维护、未认证及未知系统均安全拒绝")
  void R18_RejectUnauthorizedAndUnknown() {
    assertEquals(
        401,
        call(HttpMethod.POST, SYSTEMS, "", Map.of("code", "new", "name", "新系统"))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.POST, SYSTEMS, token(2), Map.of("code", "new", "name", "新系统"))
            .getStatusCode()
            .value());
    assertEquals(
        403, call(HttpMethod.DELETE, SYSTEMS + "/999999", token(1), null).getStatusCode().value());
    assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM systems", Integer.class));
  }

  /** 应用管理和其他管理入口一致，坏输入不能抢在身份及实际API门禁前返回。 */
  @Test
  @DisplayName("TC-R18 应用非法输入仍先检查身份权限和范围")
  void R18_AccessPrecedesInvalidInput() {
    for (String header : java.util.List.of("", token(2))) {
      int expected = header.isEmpty() ? 401 : 403;
      assertEquals(expected, call(HttpMethod.POST, SYSTEMS, header, Map.of()).getStatusCode().value());
      assertEquals(expected, call(HttpMethod.PATCH, SYSTEMS + "/bad", header, Map.of()).getStatusCode().value());
      assertEquals(expected, call(HttpMethod.GET, SYSTEMS + "/page?size=0", header, null).getStatusCode().value());
    }
  }

  /** 重复编码、空白、长度、非法状态及越界ID不能进入写入。 */
  @Test
  @DisplayName("TC-R18 应用编码冲突及字段边界不会留下部分目录")
  void R18_RejectConflictAndInvalidFields() {
    String admin = token(1);
    assertEquals(
        409,
        call(HttpMethod.POST, SYSTEMS, admin, Map.of("code", "rbac", "name", "重复"))
            .getStatusCode()
            .value());
    for (Map<String, String> body :
        java.util.List.of(
            Map.of("code", " ", "name", "空白"),
            Map.of("code", "a".repeat(101), "name", "太长"),
            Map.of("code", "valid", "name", " "),
            Map.of("code", "valid", "name", "名".repeat(192)))) {
      assertEquals(400, call(HttpMethod.POST, SYSTEMS, admin, body).getStatusCode().value());
    }
    assertEquals(
        400, call(HttpMethod.PATCH, SYSTEMS + "/2", admin, Map.of()).getStatusCode().value());
    assertEquals(
        400,
        call(HttpMethod.PATCH, SYSTEMS + "/2", admin, Map.of("connectionStatus", "UNKNOWN"))
            .getStatusCode()
            .value());
    assertEquals(
        400,
        call(HttpMethod.DELETE, SYSTEMS + "/9007199254740992", admin, null)
            .getStatusCode()
            .value());
    String original = jdbc.queryForObject("SELECT name FROM systems WHERE id=2", String.class);
    JsonNode conflict =
        call(
                HttpMethod.PATCH, SYSTEMS + "/2", admin,
                Map.of("name", "不应保存", "enabled", false, "connectionStatus", "CONNECTED"))
            .getBody();
    assertEquals("INVALID_ARGUMENT", conflict.path("code").asText());
    assertEquals(original, jdbc.queryForObject("SELECT name FROM systems WHERE id=2", String.class));
    for (String field : java.util.List.of("name", "enabled", "connectionStatus")) {
      Map<String, Object> mixed = new java.util.HashMap<>(Map.of("name", "不应保存", "enabled", false));
      mixed.put(field, null);
      assertEquals(400, call(HttpMethod.PATCH, SYSTEMS + "/2", admin, mixed).getStatusCode().value());
      assertEquals(original, jdbc.queryForObject("SELECT name FROM systems WHERE id=2", String.class));
      assertTrue(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=2", Boolean.class));
    }
  }

  /** 接受长度上限和单字段修改，启停筛选与目录当前事实一致。 */
  @Test
  @DisplayName("TC-R18 应用长度上限及启停筛选可真实往返")
  void R18_ValidBoundariesAndCurrentState() {
    String admin = token(1);
    JsonNode created = call(HttpMethod.POST, SYSTEMS, admin,
        Map.of("code", "a".repeat(100), "name", "名".repeat(191))).getBody().path("data");
    long id = created.path("id").asLong();
    assertEquals(100, created.path("code").asText().length());
    assertEquals(191, created.path("name").asText().length());
    assertEquals(200, call(HttpMethod.DELETE, SYSTEMS + "/" + id, admin, null).getStatusCode().value());
    JsonNode inactive = call(HttpMethod.GET, SYSTEMS + "/page?enabled=false", admin, null).getBody().path("data");
    assertEquals(1, inactive.path("total").asInt());
    assertEquals(id, inactive.path("items").get(0).path("id").asLong());
    assertEquals(2, call(HttpMethod.GET, SYSTEMS + "/page?enabled=true", admin, null).getBody().path("data").path("total").asInt());
    jdbc.update("UPDATE systems SET enabled=1 WHERE id=?", id);
    JsonNode legacy = call(HttpMethod.GET, SYSTEMS + "/page?enabled=false", admin, null)
        .getBody().path("data");
    assertEquals(1, legacy.path("total").asInt());
    assertEquals(id, legacy.path("items").get(0).path("id").asLong());
    assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM systems", Integer.class));
  }
}
