package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementContractFixture;
import com.municipal.rbaccore.shared.OnboardingContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 验证应用配置的授权隔离和精确前端来源。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R21OnboardingContractTest extends OnboardingContractFixture {
  private static final String ROLE_PERMISSIONS = "/api/roles/3/permissions";

  private static final String APPLICATION_ME = "/auth/me";
  private static final String APPLICATION = "/api/systems/2";

  /** 对象权限元数据与部分门禁保留，动态修改无需重启且不会恢复人工撤权。 */
  @Test
  @DisplayName("TC-R21 元数据二次维护保留主键及其他应用关系，撤销独立LOGIN即时拒绝")
  void R21_ReconfigureAndRevokeLogin() {
    String admin = token();
    assertEquals(1, jdbc.update(
        "INSERT INTO role_permissions SELECT 3,id FROM permissions"
            + " WHERE system_id=1 AND code='rbac.users.read'"));
    fixtureData().rolePermissions(3);
    Map<String, Object> desired = plan(admin);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        200);
    long originalPermission =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE system_id=2 AND code='DOC_READ'", Long.class);
    JsonNode published = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");
    desired = mutable(mapper.convertValue(published, Map.class));
    rows(desired, "operations").getFirst().put("requiresPermission", false);
    rows(desired, "permissions").get(0).put("parentCode", "");
    rows(desired, "roleGrants").stream()
        .filter(item -> ((Number) item.get("roleId")).intValue() == 3)
        .findFirst()
        .orElseThrow()
        .put("permissionCodes", List.of("sensitive", "LOGIN", "DOC_READ"));
    desired.put("entryUrl", null);
    List<Long> otherApplicationPermissions = jdbc.queryForList(
        "SELECT rp.permission_id FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
            + " WHERE rp.role_id=3 AND p.system_id=1 ORDER BY rp.permission_id", Long.class);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "activate", false),
        200);
    assertEquals(otherApplicationPermissions, jdbc.queryForList(
        "SELECT rp.permission_id FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
            + " WHERE rp.role_id=3 AND p.system_id=1 ORDER BY rp.permission_id", Long.class));
    assertEquals(
        originalPermission,
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE system_id=2 AND code='DOC_READ'", Long.class));
    String application =
        call(
                HttpMethod.POST,
                EXTERNAL_LOGIN,
                "",
                Map.of(
                    "username",
                    "stage4-4",
                    "password",
                    ManagementContractFixture.PASSWORD,
                    "systems",
                    List.of("business")),
                200)
            .path("accessToken")
            .asText();
    assertTrue(
        call(HttpMethod.GET, "/auth/api-permissions/listDocuments", application, null, 200)
            .path("allowed")
            .asBoolean());
    List<Long> ids =
        jdbc.queryForList("SELECT permission_id FROM role_permissions WHERE role_id=3", Long.class);
    List<Long> without =
        jdbc.queryForList(
            "SELECT rp.permission_id FROM role_permissions rp JOIN permissions p ON"
                + " p.id=rp.permission_id WHERE rp.role_id=3 AND p.code<>'LOGIN'",
            Long.class);
    call(HttpMethod.PUT, ROLE_PERMISSIONS, admin, Map.of("ids", without), 200);
    call(HttpMethod.GET, APPLICATION_ME, application, null, 403);
    call(HttpMethod.PUT, ROLE_PERMISSIONS, admin, Map.of("ids", ids), 200);
    call(HttpMethod.GET, APPLICATION_ME, application, null, 200);
    published = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");
    desired = mutable(mapper.convertValue(published, Map.class));
    desired.put("operations", List.of());
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        200);
    call(HttpMethod.GET, "/auth/api-permissions/listDocuments", application, null, 404);
  }

  /** 新前端来源随显式接入启用，不要求改环境变量或重启。 */
  @Test
  @DisplayName("TC-R21 新应用前端Origin启用后动态放行，移除后立即拒绝")
  void R21_DynamicIdentityOrigin() {
    String admin = token();
    HttpHeaders headers = new HttpHeaders();
    headers.setOrigin("https://documents.example");
    headers.set("Access-Control-Request-Method", "GET");
    headers.set("Access-Control-Request-Headers", "Authorization");
    assertEquals(
        403,
        http.exchange(APPLICATION_ME, HttpMethod.OPTIONS, new HttpEntity<>(headers), String.class)
            .getStatusCode()
            .value());
    Map<String, Object> desired = plan(admin);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        200);
    ResponseEntity<String> allowed =
        http.exchange(APPLICATION_ME, HttpMethod.OPTIONS, new HttpEntity<>(headers), String.class);
    assertEquals(200, allowed.getStatusCode().value());
    assertEquals("https://documents.example", allowed.getHeaders().getAccessControlAllowOrigin());
    call(HttpMethod.PATCH, APPLICATION, admin, Map.of("connectionStatus", "PENDING"), 200);
    assertEquals(
        403,
        http.exchange(APPLICATION_ME, HttpMethod.OPTIONS, new HttpEntity<>(headers), String.class)
            .getStatusCode()
            .value());
  }
}
