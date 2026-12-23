package com.municipal.rbaccore.r30;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalPersonnelFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 从部门名单选择下级员工，核对可授角色和授撤后的结果。 */
class R30FunctionalPersonnelRolesTest extends FunctionalPersonnelFixture {
  /** 部门管理者可授予下级员工候选角色，授予后由更高级别的管理员撤回。 */
  @Test
  @DisplayName("TC-R30 对下级员工授予候选角色再撤回，每次保存后重新读取")
  void R30_assignAndRevoke() throws Exception {
    String manager = token(DEPT);
    String path = userRoles(employeeUserId);
    JsonNode page = success(request("GET", assignable(employeeUserId), manager, null), 200);
    assertTrue(page.required("items").findValuesAsText("code").contains("t11-personnel"));
    assertFalse(page.required("items").findValuesAsText("code").contains("t11-full"));
    success(request("PUT", path, manager, Map.of("ids", List.of(personnelRoleId))), 200);
    JsonNode assigned = success(request("GET", path, manager, null), 200);
    assertEquals(List.of("t11-personnel"), assigned.required("roles").findValuesAsText("code"));
    success(request("PUT", path, token(ROOT), Map.of("ids", List.of())), 200);
    JsonNode revoked = success(request("GET", path, manager, null), 200);
    assertTrue(revoked.required("roles").isEmpty());
  }
}
