package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalPersonnelFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 从部门名单选择下级员工，核对可授角色和授撤后的结果。 */
class R26FunctionalPersonnelRolesTest extends FunctionalPersonnelFixture {
  /** 部门管理者可授予下级员工候选角色，授予后由更高级别的管理员撤回。 */
  @Test
  @DisplayName("TC-R26 对下级员工授予候选角色再撤回，每次保存后重新读取")
  void R26_assignAndRevoke() throws Exception {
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

  /** 使用真实角色编号复现保留、撤回和增加，拒绝时直接核对数据库。 */
  @Test
  @DisplayName("TC-R26 同一请求撤回越权时禁止部分新增，保留锁定项后可整体替换")
  void R26_rejectsPartialReplacement() throws Exception {
    long locked = role("locked", List.of(permissionIds.get("rbac.resources.write")), true);
    long old = role("old", List.of(), true);
    long added = role("added", List.of(permissionIds.get("rbac.users.read")), true);
    long employee = account("replacement", grandchildId, List.of(locked, old));
    String manager = token(DEPT);
    String path = userRoles(employee);
    List<Long> before = List.of(locked, old);
    assertError(request("PUT", path, manager, Map.of("expectedIds", before, "ids", List.of(old, added))),
        403, "MANAGEMENT_SCOPE_DENIED");
    assertEquals(before, savedRoleIds(employee));
    List<Long> after = List.of(locked, added);
    success(request("PUT", path, manager, Map.of("expectedIds", before, "ids", after)), 200);
    assertEquals(after, savedRoleIds(employee));
    assertError(request("PUT", path, manager, Map.of("expectedIds", before, "ids", List.of(locked))),
        409, "USER_ROLES_CHANGED");
    assertEquals(after, savedRoleIds(employee));
  }
}
