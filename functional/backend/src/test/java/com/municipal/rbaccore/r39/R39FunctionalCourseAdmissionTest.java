package com.municipal.rbaccore.r39;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalExternalFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** 核对课程登录资格与业务身份的边界。 */
class R39FunctionalCourseAdmissionTest extends FunctionalExternalFixture {
  /** 只授课程登录资格不派生教师或学生角色。 */
  @Test
  @DisplayName("TC-R39 只授课程登录资格不派生教师或学生角色")
  void R39_courseAdmission() throws Exception {
    fixtureData().role(4L, "fp-entry", "课程登录", "GLOBAL_CUSTOM", null, null, null);
    jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(4,100)");
    fixtureData().rolePermissions(4);
    jdbc.update("DELETE FROM user_roles WHERE user_id IN (2,3)");
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(2,4),(3,4)");
    fixtureData().userRoles(2, 3);
    for (String account : List.of("r32-employee", "r32-unassigned")) {
      JsonNode roles = request(ME, HttpMethod.GET, courseLogin(account), null, 200).required("roles");
      assertEquals(1, roles.size());
      assertEquals("fp-entry", roles.get(0).asText());
    }
  }
}
