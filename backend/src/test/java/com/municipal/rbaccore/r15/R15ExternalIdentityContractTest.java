package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证向外部应用授予角色仍须满足完整权限子集。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R15ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 候选查询和保存同时比较课程权限，未知系统即使停用也不能被过滤为空角色。 */
  @Test
  @DisplayName("TC-R15 人员授予完整子集包含课程权限，未知系统污染仍整组拒绝")
  void R15_AssignmentSubsetIncludesCourseAndRejectsUnknownSystem() {
    fixtureData().role(4L, "r29-course-project", "课程操作项目经理", "SYSTEM_BUILTIN", 2, null, null);
    fixtureData().role(5L, "r29-poison", "污染角色", "SYSTEM_BUILTIN", 2, null, null);
    fixtureData().role(6L, "r29-manager", "部门经理", "SYSTEM_BUILTIN", 3, null, null);
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(200,3,'foreign','未知系统权限','BUTTON',0)");
    jdbc.update("INSERT INTO role_permissions VALUES(4,103),(5,200)");
    jdbc.update("INSERT INTO role_permissions SELECT 6,id FROM permissions WHERE system_id=1");
    fixtureData().user(4L, "r29-manager", passwords.encode(PASSWORD), "虚构部门经理", null, null, 1, true);
    jdbc.update("INSERT INTO user_roles VALUES(4,6)");
    fixtureData().userRoles(4);
    fixtureData().rolePermissions(4, 5, 6);
    String manager =
        request(
                RBAC_LOGIN,
                HttpMethod.POST,
                null,
                Map.of("account", "r29-manager", "password", PASSWORD),
                200)
            .path("data")
            .path("token")
            .asText();
    JsonNode before =
        request(TARGET_CANDIDATES, HttpMethod.GET, manager, null, 200).path("data").path("items");
    assertFalse(containsRole(before, 4));
    assertTrue(containsRole(before, 5));
    request(TARGET_ROLES, HttpMethod.PUT, manager, Map.of("ids", List.of(4)), 403);
    jdbc.update("INSERT INTO role_permissions VALUES(6,103)");
    fixtureData().rolePermissions(6);
    JsonNode after =
        request(TARGET_CANDIDATES, HttpMethod.GET, manager, null, 200).path("data").path("items");
    assertTrue(containsRole(after, 4));
    assertTrue(containsRole(after, 5));
    request(TARGET_ROLES, HttpMethod.PUT, manager, Map.of("ids", List.of(4)), 200);
    request(TARGET_ROLES, HttpMethod.PUT, adminLogin(), Map.of("ids", List.of(5)), 200);
  }

  /** 检查真实分页候选，不能把显示名称或字符串包含当作角色身份。 */
  private boolean containsRole(JsonNode items, long id) {
    for (JsonNode item : items) {
      if (item.path("id").asLong() == id) return true;
    }
    return false;
  }
}
