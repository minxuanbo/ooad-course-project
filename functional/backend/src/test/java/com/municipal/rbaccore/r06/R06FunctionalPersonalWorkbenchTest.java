package com.municipal.rbaccore.r06;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** 核对个人工作台与公司目录的准入差异。 */
class R06FunctionalPersonalWorkbenchTest extends FunctionalManagementFixture {
  /** 仅登录员工可查自己的应用但不能读取全公司人员。 */
  @Test
  @DisplayName("TC-R06 仅登录员工可查自己的应用但不能读取全公司人员")
  void R06_personalWorkbench() throws Exception {
    String role = "fp-workbench-only";
    long roleId = createRole(role, "rbac.login");
    long userId = fixture("fp-workbench", null, role, PASSWORD);
    try {
      String bearer = token("fp-workbench", PASSWORD);
      ResponseEntity<String> response = request("GET", ME + "/workbench", bearer, null);
      assertEquals(200, response.getStatusCode().value());
      assertEquals("rbac", body(response).at("/data/applications/0/code").asText());
      assertEquals(1, body(response).at("/data/total").asInt());
      assertEquals(403, request("GET", USERS, bearer, null).getStatusCode().value());
    } finally {
      removeFixture(userId);
      removeRole(roleId);
    }
  }
}
