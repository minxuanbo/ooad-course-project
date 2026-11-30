package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OnboardingContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证应用API的导入、配置预览和目录保留。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R18OnboardingContractTest extends OnboardingContractFixture {
  private static final String CONFIGURATION = WIZARD + "/complete";

  /** 方法和路径固定引用旧接口，替代接口由显式登记和重新映射生效。 */
  @Test
  @DisplayName("TC-R18 手工保存接口，以新增和停用调整路由并保留旧编号")
  void R18_SaveManualRouteAndKeepPreviousIdentity() {
    String admin = token();
    Map<String, Object> desired = mutable(plan(admin));
    desired.put("operations", List.of());
    desired.put("roleGrants", List.of());
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired, "activate", false), 200);
    long originalId = jdbc.queryForObject(
        "SELECT id FROM api_resources WHERE system_id=2 AND http_method='GET' AND path_template='/documents'",
        Long.class);
    assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM api_operations", Integer.class));

    desired = mutable(mapper.convertValue(
        call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan"), Map.class));
    rows(desired, "apis").getFirst().put("enabled", false);
    rows(desired, "apis").add(Map.of("method", "PATCH", "path", "/documents/{id}", "enabled", true));
    rows(desired, "permissions").stream()
        .filter(item -> item.get("code").equals("DOC_READ"))
        .findFirst()
        .orElseThrow()
        .put("apiKeys", List.of("PATCH /documents/{id}"));
    Map<String, Object> removed = mutable(desired);
    rows(removed, "apis").removeFirst();
    assertEquals("ONBOARDING_INVALID",
        call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", removed, "activate", false), 400)
            .path("code").asText());
    assertTrue(jdbc.queryForObject("SELECT enabled FROM api_resources WHERE id=?", Boolean.class, originalId));
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired, "activate", false), 200);
    assertFalse(jdbc.queryForObject("SELECT enabled FROM api_resources WHERE id=?", Boolean.class, originalId));
    assertEquals("/documents",
        jdbc.queryForObject("SELECT path_template FROM api_resources WHERE id=?", String.class, originalId));
    long replacementId = jdbc.queryForObject(
        "SELECT api_id FROM permission_apis pa JOIN permissions p ON p.id=pa.permission_id"
            + " WHERE p.system_id=2 AND p.code='DOC_READ'",
        Long.class);
    assertNotEquals(originalId, replacementId);
    assertEquals("PATCH", jdbc.queryForObject(
        "SELECT http_method FROM api_resources WHERE id=?", String.class, replacementId));
    assertEquals("/documents/{id}", jdbc.queryForObject(
        "SELECT path_template FROM api_resources WHERE id=?", String.class, replacementId));
  }

  /** 向导读取既有目录，不在预览时偷偷登记或重授。 */
  @Test
  @DisplayName("TC-R18 管理员读取既有待接入应用的向导快照")
  void R18_SnapshotAndReadOnlyImport() {
    String admin = token();
    JsonNode snapshot = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data");
    assertEquals("business", snapshot.path("system").path("code").asText());
    assertEquals(64, snapshot.path("plan").path("baseFingerprint").asText().length());
    long before = jdbc.queryForObject("SELECT COUNT(*) FROM api_resources", Long.class);
    JsonNode preview =
        call(
                HttpMethod.POST,
                WIZARD + "/import",
                admin,
                Map.of(
                    "document",
                    "{\"openapi\":\"3.0.3\",\"paths\":{\"/documents\":{\"get\":{\"operationId\":\"listDocuments\"}}}}"),
                200)
            .path("data");
    assertEquals("listDocuments", preview.path("operations").get(0).path("operationId").asText());
    assertTrue(preview.path("operations").get(0).path("requiresPermission").asBoolean());
    assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM api_resources", Long.class));
  }

  /** 二次配置可以撤映射和角色子集，但不能删除已经登记的API。 */
  @Test
  @DisplayName("TC-R18 保留目录并明确撤回映射，旧接口不允许无痕删除")
  void R18_RevokeMappingAndRetainApi() {
    String admin = token();
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", plan(admin), "businessConfirmed", true, "revocationConfirmed", true),
        200);
    Map<String, Object> desired =
        mutable(
            mapper.convertValue(
                call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan"),
                Map.class));
    Map<String, Object> removed = mutable(desired);
    removed.put("apis", List.of());
    assertFalse(
        call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", removed), 200)
            .path("data")
            .path("configurationValid")
            .asBoolean());
    for (Map<String, Object> permission : rows(desired, "permissions")) {
      if (permission.get("code").equals("DOC_READ")) {
        permission.put("type", "BUTTON");
        permission.put("apiKeys", List.of());
        permission.put("parentCode", "");
      }
    }
    rows(desired, "operations").getFirst().put("requiresPermission", false);
    rows(desired, "roleGrants").stream()
        .filter(row -> ((Number) row.get("roleId")).intValue() == 3)
        .findFirst()
        .orElseThrow()
        .put("permissionCodes", List.of("LOGIN", "sensitive"));
    desired.put("entryUrl", " ");
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        200);
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM permission_apis pa JOIN permissions p ON p.id=pa.permission_id"
                + " WHERE p.system_id=2",
            Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject("SELECT COUNT(*) FROM api_resources WHERE system_id=2", Integer.class));
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=3");
    assertFalse(
        call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", plan(admin)), 200)
            .path("data")
            .path("configurationValid")
            .asBoolean());
  }
}
