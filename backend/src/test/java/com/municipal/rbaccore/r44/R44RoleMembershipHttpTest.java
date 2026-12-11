package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 验证查询和写入在使用角色关系前执行完整性校验。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R44RoleMembershipHttpTest extends OrganizationManagementHttpFixture {
  /** 员工角色关系异常时，角色筛选不能返回错误的总数。 */
  @Test
  @DisplayName("TC-R44 角色筛选校验分页前的人员关系")
  void R44_verifiesRoleFilterBeforePaging() {
    String admin = token(1);
    String filter = USERS + "?roleId=3&page=20&size=1";
    ResponseEntity<JsonNode> before = call(HttpMethod.GET, filter, admin, null);
    assertEquals(200, before.getStatusCode().value());
    assertEquals(1, before.getBody().path("data").path("total").asInt());

    jdbc.update("DELETE FROM user_roles WHERE user_id=4 AND role_id=3");
    assertRejectedAndAudited(call(HttpMethod.GET, filter, admin, null));
  }

  /** 部门角色移除不能将不可信的缺失关联当作尚未分配。 */
  @Test
  @DisplayName("TC-R44 取消部门角色可用性前校验员工的已签名角色集合")
  void R44_keepsDepartmentRoleWhenMembershipIsUntrusted() {
    String admin = token(1);
    fixtureData().role(null, "r44-legacy-role", "虚构审计角色", "DEPARTMENT_CUSTOM", null, 2L, null);
    long role = jdbc.queryForObject("SELECT id FROM roles WHERE code='r44-legacy-role'", Long.class);
    jdbc.update("DELETE FROM user_roles WHERE user_id=4");
    fixtureData().userRoles(4);
    assertEquals(200, call(HttpMethod.PUT, USERS + "/4/roles", admin,
        Map.of("ids", List.of(role))).getStatusCode().value());
    Map<String, Object> unavailable = Map.of("roleId", role, "roleAllowed", false);
    String department = DEPARTMENTS + "/2";
    assertEquals(409, call(HttpMethod.PATCH, department, admin, unavailable).getStatusCode().value());

    jdbc.update("DELETE FROM user_roles WHERE user_id=4 AND role_id=?", role);
    assertRejectedAndAudited(call(HttpMethod.PATCH, department, admin, unavailable));
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(4,?)", role);
    assertEquals(409, call(HttpMethod.PATCH, department, admin, unavailable).getStatusCode().value());
  }

  /** 完整性拒绝写入可按响应标识追溯的审计。 */
  private void assertRejectedAndAudited(ResponseEntity<JsonNode> response) {
    assertEquals(500, response.getStatusCode().value());
    assertEquals("PERSONNEL_DATA_INVALID", response.getBody().path("code").asText());
    Map<String, Object> audit = jdbc.queryForMap(
        "SELECT allowed,reason FROM authorization_logs WHERE request_id=?",
        response.getHeaders().getFirst("X-Request-Id"));
    assertFalse((Boolean) audit.get("allowed"));
    assertEquals("PERSONNEL_DATA_INVALID", audit.get("reason"));
  }
}
