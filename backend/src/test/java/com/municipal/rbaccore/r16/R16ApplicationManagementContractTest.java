package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationManagementContractFixture;
import java.util.List;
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
class R16ApplicationManagementContractTest extends ApplicationManagementContractFixture {
  /** 停用外部应用和修改管理端名称互不影响。 */
  @Test
  @DisplayName("TC-R16 单独停用外部应用，管理端改名保留原启用状态")
  void R16_disableAndRenameIndependently() {
    String admin = token(1);
    JsonNode result = call(HttpMethod.PATCH, SYSTEMS + "/2", admin,
        Map.of("enabled", false)).getBody();
    assertEquals("OK", result.path("code").asText());
    assertFalse(result.at("/data/enabled").asBoolean(true));
    JsonNode renamed = call(HttpMethod.PATCH, SYSTEMS + "/1", admin,
        Map.of("name", "权限中心")).getBody();
    assertEquals("权限中心", renamed.at("/data/name").asText());
    assertTrue(renamed.at("/data/enabled").asBoolean());
  }
  /** 新应用自动启用，固定登录资格不会自动授予任何人。 */
  @Test
  @DisplayName("TC-R16 新应用只含独立登录资格，未登记接口也可停用再启用")
  void R16_CreateReviseRemoveAndRestore() {
    String admin = token(1);
    ResponseEntity<JsonNode> created =
        call(HttpMethod.POST, SYSTEMS, admin, Map.of("code", "third-system", "name", "第三个系统"));
    assertEquals(201, created.getStatusCode().value(), String.valueOf(created.getBody()));
    JsonNode system = created.getBody().path("data");
    long id = system.path("id").asLong();
    assertTrue(id > 0);
    assertTrue(system.path("enabled").asBoolean());
    assertEquals(1, jdbc.queryForObject(
        "SELECT COUNT(*) FROM permissions WHERE system_id=? AND code='LOGIN'"
            + " AND parent_id IS NULL AND enabled=1", Integer.class, id));
    assertEquals(0, jdbc.queryForObject(
        "SELECT COUNT(*) FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
            + " WHERE p.system_id=?", Integer.class, id));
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
    JsonNode active = call(HttpMethod.PATCH, SYSTEMS + "/" + id, admin,
        Map.of("enabled", true)).getBody().path("data");
    assertTrue(active.path("enabled").asBoolean());
    assertEquals("第三系统改名", active.path("name").asText());
    assertEquals(
        0,
        jdbc.queryForObject("SELECT COUNT(*) FROM api_resources WHERE system_id=?", Integer.class, id));
  }

  /** 独立API和可信根都不可被界面输入代替。 */
  @Test
  @DisplayName("TC-R16 未授予应用维护、未认证及未知系统均安全拒绝")
  void R16_RejectUnauthorizedAndUnknown() {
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
  @DisplayName("TC-R16 应用非法输入仍先检查身份权限和范围")
  void R16_AccessPrecedesInvalidInput() {
    for (String header : List.of("", token(2))) {
      int expected = header.isEmpty() ? 401 : 403;
      assertEquals(expected, call(HttpMethod.POST, SYSTEMS, header, Map.of()).getStatusCode().value());
      assertEquals(expected, call(HttpMethod.PATCH, SYSTEMS + "/bad", header, Map.of()).getStatusCode().value());
      assertEquals(expected, call(HttpMethod.GET, SYSTEMS + "/page?size=0", header, null).getStatusCode().value());
    }
  }

  /** 重复编码、空白、长度、非法状态及越界ID不能进入写入。 */
  @Test
  @DisplayName("TC-R16 应用编码冲突及字段边界不会留下部分目录")
  void R16_RejectConflictAndInvalidFields() {
    String admin = token(1);
    ResponseEntity<JsonNode> duplicate =
        call(HttpMethod.POST, SYSTEMS, admin, Map.of("code", "rbac", "name", "重复"));
    assertEquals(409, duplicate.getStatusCode().value());
    assertEquals("APPLICATION_CODE_CONFLICT", duplicate.getBody().path("code").asText());
    for (Map<String, String> body :
        List.of(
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
        call(HttpMethod.PATCH, SYSTEMS + "/2", admin, Map.of("enabled", "UNKNOWN"))
            .getStatusCode()
            .value());
    assertEquals(
        400,
        call(HttpMethod.DELETE, SYSTEMS + "/9007199254740992", admin, null)
            .getStatusCode()
            .value());
    String original = jdbc.queryForObject("SELECT name FROM systems WHERE id=2", String.class);
    for (String field : List.of("name", "enabled")) {
      Map<String, Object> mixed = new java.util.HashMap<>(Map.of("name", "不应保存", "enabled", false));
      mixed.put(field, null);
      assertEquals(400, call(HttpMethod.PATCH, SYSTEMS + "/2", admin, mixed).getStatusCode().value());
      assertEquals(original, jdbc.queryForObject("SELECT name FROM systems WHERE id=2", String.class));
      assertTrue(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=2", Boolean.class));
    }
  }

  /** 接受长度上限和单字段修改，启停筛选与目录当前事实一致。 */
  @Test
  @DisplayName("TC-R16 应用长度上限及启停筛选可真实往返")
  void R16_ValidBoundariesAndCurrentState() {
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

  }

  /** 将操作人放在可信根，分别验证管理级别和修改权限，避免由部门范围提前拒绝。 */
  @Test
  @DisplayName("TC-R16 登记应用同时要求有效五级和新增、修改两项授权")
  void R16_registrationRequiresAdministratorAndBothRoutes() {
    jdbc.update("UPDATE users SET department_id=1 WHERE id=2");
    fixtureData().person(2);
    jdbc.update("INSERT INTO role_permissions(role_id,permission_id)"
        + " SELECT 2,id FROM permissions WHERE code='rbac.systems.create'");
    fixtureData().rolePermissions(2);
    String manager = token(2);
    Map<String, String> body = Map.of("code", "library", "name", "图书馆");
    ResponseEntity<JsonNode> insufficientLevel = call(HttpMethod.POST, SYSTEMS, manager, body);
    assertEquals(403, insufficientLevel.getStatusCode().value());
    assertEquals("MANAGEMENT_SCOPE_DENIED", insufficientLevel.getBody().path("code").asText());

    jdbc.update("UPDATE roles SET management_level=5 WHERE id=2");
    ResponseEntity<JsonNode> missingEdit = call(HttpMethod.POST, SYSTEMS, manager, body);
    assertEquals(403, missingEdit.getStatusCode().value());
    assertEquals("PERMISSION_DENIED", missingEdit.getBody().path("code").asText());
    assertEquals(0, jdbc.queryForObject(
        "SELECT COUNT(*) FROM systems WHERE code='library'", Integer.class));

    jdbc.update("INSERT INTO role_permissions(role_id,permission_id)"
        + " SELECT 2,id FROM permissions WHERE code='rbac.systems.write'");
    fixtureData().rolePermissions(2);
    assertEquals(201, call(HttpMethod.POST, SYSTEMS, manager, body).getStatusCode().value());
  }

  /** 地址更新失败时，同一补丁提交的名称也不能保存。 */
  @Test
  @DisplayName("TC-R16 RBAC 自身和缺少登录资料的外部应用均拒绝设置入口")
  void R16_entryRequiresExternalLoginProfile() {
    String admin = token(1);
    Map<String, String> body = Map.of("entryUrl", "https://books.example", "name", "新名称");
    ResponseEntity<JsonNode> internal = call(HttpMethod.PATCH, SYSTEMS + "/1", admin, body);
    assertEquals(400, internal.getStatusCode().value());
    assertEquals("INVALID_ARGUMENT", internal.getBody().path("code").asText());
    ResponseEntity<JsonNode> external = call(HttpMethod.PATCH, SYSTEMS + "/2", admin, body);
    assertEquals(400, external.getStatusCode().value());
    assertEquals("APPLICATION_CONFIGURATION_INVALID", external.getBody().path("code").asText());
    assertEquals(List.of("RBAC", "业务系统"),
        jdbc.queryForList("SELECT name FROM systems ORDER BY id", String.class));
    assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM application_profiles", Integer.class));
  }

  /** 可选入口在资料中维护，危险协议、凭据和片段不得成为跳转地址。 */
  @Test
  @DisplayName("TC-R16 入口地址可新增、修改、清除，非法输入不创建应用")
  void R16_applicationEntry() {
    String admin = token(1);
    for (String bad : List.of("javascript:alert(1)", "https://u:p@example.com",
        "https://example.com/#fragment", "not a url", "ftp://example.com",
        "https://example.com:0", "http://example.com:65536")) {
      assertEquals(400, call(HttpMethod.POST, SYSTEMS, admin,
          Map.of("code", "books", "name", "图书", "entryUrl", bad)).getStatusCode().value());
    }
    String url = "https://books.example:65535/library";
    JsonNode created = call(HttpMethod.POST, SYSTEMS, admin,
        Map.of("code", "books", "name", "图书", "entryUrl", url)).getBody().path("data");
    assertEquals(url, created.path("entryUrl").asText());
    String path = SYSTEMS + "/" + created.path("id").asLong();
    assertEquals(url, call(HttpMethod.PATCH, path, admin, Map.of("name", "图书馆"))
        .getBody().at("/data/entryUrl").asText());
    String updated = "http://books.example:1/new";
    assertEquals(updated, call(HttpMethod.PATCH, path, admin, Map.of("entryUrl", updated))
        .getBody().at("/data/entryUrl").asText());
    assertTrue(call(HttpMethod.PATCH, path, admin, Map.of("entryUrl", ""))
        .getBody().at("/data/entryUrl").isNull());
  }
}
