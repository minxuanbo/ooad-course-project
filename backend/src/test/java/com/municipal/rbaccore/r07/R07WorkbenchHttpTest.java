package com.municipal.rbaccore.r07;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 验证个人工作台强制按当前身份查询。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R07WorkbenchHttpTest extends ManagementHttpFixture {
  /** 多应用按当前资格筛选后分页，停用或撤权后同一令牌不能取回入口。 */
  @Test
  @DisplayName("TC-R07 跨应用搜索、分页及停用撤权")
  void R07_OnlyCurrentApplications() throws Exception {
    String role = "r07-multiple";
    long roleId = createRole(role, "rbac.login");
    long userId = fixture("r07-multi", "19907000002", role, PASSWORD);
    java.util.List<Long> systems = new java.util.ArrayList<>();
    try {
      for (int index = 0; index < 9; index++) {
        String code = "r07-portal-" + index;
        jdbc.update("INSERT INTO systems(code,name,enabled) VALUES(?,?,1)", code, "入口" + index);
        long system = jdbc.queryForObject("SELECT id FROM systems WHERE code=?", Long.class, code);
        systems.add(system);
        jdbc.update("INSERT INTO application_profiles(system_id,login_permission_code,entry_url)"
            + " VALUES(?,'SIGN_IN',?)", system, "https://example.org/" + index);
        jdbc.update("INSERT INTO permissions(system_id,code,name,type,enabled)"
            + " VALUES(?,?,'登录','MENU',1)", system, index == 8 ? "OTHER" : "SIGN_IN");
        jdbc.update("INSERT INTO role_permissions SELECT ?,id FROM permissions WHERE system_id=?",
            roleId, system);
      }
      fixtureData().rolePermissions(roleId);
      String bearer = token("r07-multi", PASSWORD);
      String path = "/api/me/workbench?q=r07-portal&size=6";
      JsonNode second = body(request("GET", path + "&page=1", bearer, null)).path("data");
      assertEquals(8, second.path("total").asInt());
      assertEquals(2, second.path("applications").size());
      assertEquals("https://example.org/6", second.at("/applications/0/entryUrl").asText());
      jdbc.update("UPDATE systems SET enabled=0 WHERE id=?", systems.get(0));
      jdbc.update("UPDATE systems SET connection_status='PENDING' WHERE id=?", systems.get(1));
      jdbc.update("DELETE FROM role_permissions WHERE role_id=? AND permission_id IN"
          + " (SELECT id FROM permissions WHERE system_id=?)", roleId, systems.get(2));
      fixtureData().rolePermissions(roleId);
      JsonNode first = body(request("GET", path, bearer, null)).path("data");
      assertEquals(5, first.path("total").asInt());
      assertEquals("r07-portal-3", first.at("/applications/0/code").asText());
    } finally {
      removeFixture(userId);
      removeRole(roleId);
      for (long system : systems) {
        jdbc.update("DELETE FROM application_profiles WHERE system_id=?", system);
        jdbc.update("DELETE FROM permissions WHERE system_id=?", system);
        jdbc.update("DELETE FROM systems WHERE id=?", system);
      }
    }
  }

  /** 只授登录即可访问本人入口，不能指定其他人的记录或读取组织统计。 */
  @Test
  @DisplayName("TC-R07 工作台仅返回本人的有效应用和成功登录")
  void R07_LoginOnlyWorkbench() throws Exception {
    String role = "r07-workbench";
    long roleId = createRole(role, "rbac.login");
    long id = fixture("r07-portal", "19907000001", role, PASSWORD);
    try {
      String path = "/api/me/workbench";
      assertEquals(401, request("GET", path, null, null).getStatusCode().value());
      token("r07-portal", PASSWORD);
      token("admin", ADMIN_PASSWORD);
      String bearer = token("r07-portal", PASSWORD);
      org.springframework.http.ResponseEntity<String> response =
          request("GET", path + "?userId=1", bearer, null);
      assertEquals(200, response.getStatusCode().value(), response::getBody);
      JsonNode data = body(response).path("data");
      assertEquals(1, data.path("applications").size());
      assertEquals("rbac", data.at("/applications/0/code").asText());
      assertTrue(data.path("historyAvailable").asBoolean());
      assertEquals(1, data.path("recent").size());
      assertEquals("rbac", data.at("/recent/0/code").asText());
      assertTrue(data.path("previousLogin").isObject());
      assertEquals(1, data.path("total").asInt());
      assertEquals(400, request("GET", path + "?size=101", bearer, null).getStatusCode().value());
      assertEquals(400, request("GET", path + "?page=-1", bearer, null).getStatusCode().value());
      assertEquals(0, body(request("GET", path + "?q=unassigned", bearer, null))
          .at("/data/total").asInt());
      assertFalse(data.has("totalUsers"));
      assertFalse(data.toString().contains("admin"));
      assertFalse(data.toString().contains("127.0.0.1"));
      assertEquals(403, request("GET", "/api/overview", bearer, null).getStatusCode().value());
      assertEquals(403, request("GET", "/api/users", bearer, null).getStatusCode().value());
    } finally {
      removeFixture(id);
      removeRole(roleId);
    }
  }
}
