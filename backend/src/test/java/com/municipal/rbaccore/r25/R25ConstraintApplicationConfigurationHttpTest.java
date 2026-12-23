package com.municipal.rbaccore.r25;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationConfigurationContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 外部应用配置的批量写入也遵守角色权限约束。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R25ConstraintApplicationConfigurationHttpTest extends ApplicationConfigurationContractFixture {
  private static final String CONFIGURATION = CONFIGURATION_ROOT + "/save";
  private static final String CONSTRAINTS = "/api/role-constraints";

  /** 外部配置元数据和授权子集在同一事务中回滚，撤销规则后可重试。 */
  @Test
  @DisplayName("TC-R25-N 应用配置保存冲突时保留应用元数据与权限")
  void R25_RejectsConflictingApplicationConfigurationSnapshot() {
    String admin = token();
    Map<String, Object> original = mutable(plan(admin));
    original.put("roleGrants", List.of(Map.of("roleId", 3, "permissionCodes", List.of("sensitive"))));
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", original), 200);
    Long document = jdbc.queryForObject(
        "SELECT id FROM permissions WHERE system_id=2 AND code='DOC_READ'", Long.class);
    long ruleId = call(HttpMethod.POST, CONSTRAINTS, admin, Map.of(
        "name", "业务权限互斥",
        "relation", "ROLE_PERMISSION",
        "type", "MUTEX",
        "memberIds", List.of(999L, document)), 201).path("data").path("id").asLong();

    JsonNode before = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan");
    Map<String, Object> conflicting = mutable(plan(admin));
    rows(conflicting, "permissions").get(2).put("name", "不应保留的新名称");
    assertEquals("RBAC_CONSTRAINT_VIOLATION", call(HttpMethod.POST, CONFIGURATION, admin,
        Map.of("plan", conflicting), 409).path("code").asText());
    assertEquals(before, call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan"));
    call(HttpMethod.DELETE, CONSTRAINTS + "/" + ruleId, admin, null, 204);
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", conflicting), 200);
    assertEquals(1, jdbc.queryForObject(
        "SELECT COUNT(*) FROM role_permissions WHERE role_id=3 AND permission_id=?",
        Integer.class, document));
  }
}
