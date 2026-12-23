package com.municipal.rbaccore.r22;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.PermissionAssignments;
import com.municipal.rbaccore.service.functional.core.PermissionAssignments.Permission;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对现行人员菜单和旧版回执的读取范围。 */
class R22FunctionalMenuRoutesTest {
  private static final String USERS = "/api/users";
  private static final String DEPARTMENTS = "/api/departments/tree";

  /** 现行人员菜单同时允许两项读取，不包含写操作。 */
  @Test
  @DisplayName("TC-R22 人员管理菜单只授予人员列表和部门树读取")
  void R22_personnelMenuReads() {
    assertEquals(
        List.of(new RbacCatalog.Route("GET", USERS),
            new RbacCatalog.Route("GET", DEPARTMENTS)),
        RbacCatalog.menuRoutes().get("rbac.workspace"));
  }

  /** 旧回执只按原菜单重算并且不可篡改。 */
  @Test
  @DisplayName("TC-R22 旧回执只按原菜单重算并且不可篡改")
  void R22_menuRoutes() {
    Map<String, List<RbacCatalog.Route>> routes = RbacCatalog.receiptMenuRoutes();
    assertEquals(7, routes.size());
    assertEquals(List.of(new RbacCatalog.Route("GET", USERS)), routes.get("rbac.workspace"));
    assertEquals(2, routes.get("rbac.resources.menu").size());
    assertThrows(UnsupportedOperationException.class, routes::clear);
  }

  /** 角色允许跨应用选权，返回的计划必须准确对应所请求的编号。 */
  @Test
  @DisplayName("TC-R22 跨应用选权拒绝同数量错号，空列表明确清空")
  void R22_resolvesExactPermissionSet() {
    List<Permission> facts = List.of(new Permission(1L, "rbac", true, true),
        new Permission(2L, "course", true, false));
    Set<String> apps = Set.of("rbac", "course");
    assertEquals(Set.of(1L, 2L),
        PermissionAssignments.replacement(List.of(2L, 1L), facts, apps).orElseThrow());
    assertTrue(PermissionAssignments.replacement(List.of(1L, 3L), facts, apps).isEmpty());
    assertTrue(PermissionAssignments.replacement(List.of(1L, 1L), facts, apps).isEmpty());
    assertTrue(PermissionAssignments.replacement(
        List.of(1L, 1L), List.of(facts.getFirst(), facts.getFirst()), apps).isEmpty());
    assertTrue(PermissionAssignments.replacement(List.of(1L), facts, apps).isEmpty());
    assertTrue(PermissionAssignments.replacement(
        List.of(1L), List.of(new Permission(1L, "rbac", false, true)), apps).isEmpty());
    assertTrue(PermissionAssignments.replacement(List.of(), List.of(), apps).orElseThrow().isEmpty());
  }
}
