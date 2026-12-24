package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.StructuredOrganizationFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对可读范围与写权限的独立判断。 */
class R11StructuredDepartmentWriteFlagsTest extends StructuredOrganizationFixture {
  /** 按钮取决于真实路由和人员级别，不能由管理员名称或树根位置推断。 */
  @Test
  @DisplayName("TC-R11 结构化部门按钮逐项受路由、级别和节点类型控制")
  void R11_projectsIndependentDepartmentCapabilities() {
    for (Set<RbacCatalog.Route> routes :
        List.of(Set.<RbacCatalog.Route>of(), Set.of(CREATE), Set.of(EDIT), Set.of(DELETE))) {
      Fixture f = new Fixture();
      when(f.permissions.routes(1L)).thenReturn(routes);
      List<DepartmentResult> rows = f.departmentService.list(HEADER);
      assertEquals(routes.contains(CREATE), rows.getFirst().getCanCreate());
      assertEquals(routes.contains(EDIT), rows.getFirst().getCanEdit());
      assertFalse(rows.getFirst().getCanDelete());
      assertFalse(rows.get(1).getCanDelete(), "存在下级仍不得删除");
      assertEquals(routes.contains(DELETE), rows.get(2).getCanDelete());
      assertFalse(rows.get(2).getCanCreate());
    }
    Fixture employee = new Fixture();
    when(employee.authority.level(employee.actor)).thenReturn(1);
    assertTrue(
        employee.departmentService.list(HEADER).stream()
            .noneMatch(row -> row.getCanEdit() || row.getCanCreate()));
    Fixture local = new Fixture();
    when(local.scope.isGlobal(local.actor)).thenReturn(false);
    assertFalse(local.departmentService.list(HEADER).getFirst().getCanEdit());
    Fixture unusual = new Fixture();
    unusual.child.setType(DepartmentType.HEADQUARTERS);
    assertFalse(unusual.departmentService.list(HEADER).get(1).getCanCreate());
    Fixture owned = new Fixture();
    when(owned.roles.deletionBlockedDepartmentIds()).thenReturn(Set.of(3L));
    assertFalse(owned.departmentService.list(HEADER).get(2).getCanDelete());
  }

  /** 管理子树之外的节点可见，写标记仍取决于人员归属。 */
  @Test
  @DisplayName("TC-R11 Structured 全组织目录保留跨范围只读节点")
  void R11_directoryKeepsParentAndReadOnlyNodes() {
    Fixture f = new Fixture();
    CurrentIdentity manager = new CurrentIdentity(1L, "manager", 2L);
    when(f.auth.require(HEADER)).thenReturn(manager);
    when(f.authority.level(manager)).thenReturn(3);
    when(f.scope.allowedIds(manager)).thenReturn(List.of(2L, 3L));
    List<DepartmentResult> rows = f.departmentService.list(HEADER);
    assertEquals(List.of(1L, 2L, 3L), rows.stream().map(DepartmentResult::getId).toList());
    assertEquals(1L, rows.get(1).getParentId());
    assertFalse(rows.getFirst().getCanCreate());
    assertFalse(rows.getFirst().getCanEdit());
    assertFalse(rows.getFirst().getCanDelete());
    assertTrue(rows.get(1).getCanCreate());
    assertFalse(rows.get(1).getCanEdit());
    assertTrue(rows.get(2).getCanEdit());
    assertTrue(rows.get(2).getCanDelete());
  }
}
