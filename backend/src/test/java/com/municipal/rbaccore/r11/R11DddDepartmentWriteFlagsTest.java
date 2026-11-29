package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.support.DddDepartmentView;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import com.municipal.rbaccore.shared.DepartmentProjectionFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对可读范围与写权限的独立判断。 */
class R11DddDepartmentWriteFlagsTest extends DepartmentProjectionFixture {
  /** 每项真实路由能力独立决定对应按钮，不能因级别为5就全部启用。 */
  @Test
  @DisplayName("TC-R11 按钮分别受创建改名删除路由控制，根和非空节点不能删除")
  void R11_routesAndOccupancyIndependentlyControlButtons() {
    OrganizationFacts facts = new OrganizationFacts(1L, List.of(root, child, project));
    for (Set<Route> routes : List.of(Set.<Route>of(), Set.of(CREATE), Set.of(EDIT), Set.of(DELETE))) {
      DddDepartmentView.View view = view(root.id(), routes).build(person(root, 5), facts);
      assertEquals(List.of(1L, 2L, 3L), view.tree().stream().map(row -> row.getId()).toList());
      assertEquals(routes.contains(CREATE), view.tree().getFirst().getCanCreate());
      assertEquals(routes.contains(EDIT), view.tree().getFirst().getCanEdit());
      assertFalse(view.tree().getFirst().getCanDelete());
      assertFalse(view.tree().get(1).getCanDelete(), "有下级的空部门仍不能删除");
      assertFalse(view.tree().get(2).getCanCreate(), "项目没有下级");
      assertEquals(routes.contains(DELETE), view.tree().get(2).getCanDelete());
    }
  }

  /** 目录显示可读的外部节点，局部总览只投影本部门及其下级。 */
  @Test
  @DisplayName("TC-R11 DDD 全组织目录保留父链并禁用范围外写入")
  void R11_directoryKeepsParentAndReadOnlyNodes() {
    Department sibling =
        new Department(4L, "sibling", "同级", 1L, Department.Type.DEPARTMENT, false);
    DddDepartmentView departmentView = view(2L, Set.of(CREATE, EDIT, DELETE));
    OrganizationFacts facts = new OrganizationFacts(1L, List.of(root, child, project, sibling));
    DddDepartmentView.View result = departmentView.build(person(child, 3), facts, 1L);
    assertEquals(List.of(1L, 2L, 3L, 4L), result.tree().stream().map(row -> row.getId()).toList());
    assertEquals(1L, result.tree().get(1).getParentId());
    assertTrue(result.tree().get(1).getCanCreate());
    assertFalse(result.tree().get(1).getCanEdit());
    assertTrue(result.tree().get(2).getCanEdit());
    assertFalse(result.tree().get(3).getCanCreate());
    assertFalse(result.tree().get(3).getCanEdit());
    assertFalse(result.tree().get(3).getCanDelete());
  }

  /** 异常总公司类型保留原节点资料，不能获得可信根的新增与编辑能力。 */
  @Test
  @DisplayName("TC-R11 非可信根的总公司类型受局部节点操作限制")
  void R11_untrustedHeadquartersTypeCannotAcquireRootCapabilities() {
    Department untrusted =
        new Department(2L, "legacy", "旧类型", 1L, Department.Type.HEADQUARTERS, false);
    DddDepartmentView.View result =
        view(2L, Set.of(CREATE, EDIT, DELETE))
            .build(person(untrusted, 5), new OrganizationFacts(1L, List.of(root, untrusted)));
    assertEquals(1, result.tree().size());
    assertNull(result.tree().getFirst().getParentId());
    assertFalse(result.tree().getFirst().getCanCreate());
    assertFalse(result.tree().getFirst().getCanEdit());
    assertFalse(result.tree().getFirst().getCanDelete());
  }
}
