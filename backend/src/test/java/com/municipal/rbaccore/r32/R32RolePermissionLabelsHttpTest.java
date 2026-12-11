package com.municipal.rbaccore.r32;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 角色选权摘要使用已授条目的业务名称及登录标记。 */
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
class R32RolePermissionLabelsHttpTest extends ExternalIdentityContractFixture {
  private static final String PERMISSION_TREE = "/api/permissions/tree";

  /** 只读角色详情可解释已有授权，读取别的目录仍要求独立的 API 权限。 */
  @Test
  @DisplayName("TC-R32 只读角色详情返回跨应用已选业务标签及登录标记")
  void R32_SelectedNamesDoNotRequireResourceDirectoryAccess() {
    jdbc.update(
        "INSERT INTO role_permissions(role_id,permission_id)"
            + " SELECT 3,id FROM permissions WHERE system_id=1"
            + " AND code IN ('rbac.login','rbac.roles.permissions.read')");
    jdbc.update(
        "INSERT INTO role_permissions(role_id,permission_id)"
            + " SELECT 2,id FROM permissions WHERE system_id=1 AND code='rbac.login'");
    fixtureData().rolePermissions(2, 3);
    jdbc.update("UPDATE permissions SET name='进入管理端' WHERE code='rbac.login'");
    jdbc.update("UPDATE permissions SET code='COURSE_ACCESS',name='进入课程' WHERE id=100");
    jdbc.update("UPDATE permissions SET name='新建学期' WHERE id=103");
    jdbc.update(
        "INSERT INTO application_profiles(system_id,login_permission_code) VALUES(2,'COURSE_ACCESS')");
    String reader =
        request(
                RBAC_LOGIN,
                HttpMethod.POST,
                null,
                Map.of("account", "r29-unassigned", "password", PASSWORD),
                200)
            .path("data")
            .path("token")
            .asText();

    request(PERMISSION_TREE, HttpMethod.GET, reader, null, 403);
    JsonNode selected = request(ROLE_PERMISSIONS, HttpMethod.GET, reader, null, 200).path("data");
    List<Long> ids = new ArrayList<>();
    selected.path("ids").forEach(item -> ids.add(item.asLong()));
    List<Long> itemIds = new ArrayList<>();
    List<String> logins = new ArrayList<>();
    for (JsonNode item : selected.path("items")) {
      itemIds.add(item.path("id").asLong());
      assertEquals(5, item.size());
      if (item.path("login").asBoolean()) {
        logins.add(item.path("systemId").asInt() + ":" + item.path("name").asText());
      }
      if (item.path("id").asLong() == 103L) {
        assertEquals("新建学期", item.path("name").asText());
        assertEquals("API", item.path("type").asText());
        assertFalse(item.path("login").asBoolean());
      }
    }
    assertFalse(ids.isEmpty());
    assertEquals(ids, itemIds);
    assertEquals(Set.of("1:进入管理端", "2:进入课程"), Set.copyOf(logins));
    assertEquals(2, logins.size());
  }
}
