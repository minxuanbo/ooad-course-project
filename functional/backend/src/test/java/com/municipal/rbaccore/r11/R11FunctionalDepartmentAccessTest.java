package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.user.DepartmentResult;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 检查函数式目录、部门预检和写入共享的组织事实。 */
class R11FunctionalDepartmentAccessTest extends FunctionalOrganizationFixture {
  /** 部门按钮分别取决于路由和角色归属，根不可删除。 */
  @Test
  @DisplayName("TC-R11 函数式部门按钮按各自路由及部门占用计算")
  void R11_showOnlyAuthorizedDepartmentActions() {
    for (RbacCatalog.Route route : List.of(CREATE, EDIT, DELETE)) {
      when(permissions.routes(1L)).thenReturn(Set.of(route));
      List<DepartmentResult> tree = organization.list(HEADER);
      assertEquals(route.equals(CREATE), tree.getLast().getCanCreate());
      assertEquals(route.equals(EDIT), tree.getLast().getCanEdit());
      assertEquals(route.equals(DELETE), tree.getLast().getCanDelete());
      assertFalse(tree.getFirst().getCanDelete());
    }
    when(roles.deletionBlockedDepartmentIds()).thenReturn(Set.of(2L));
    assertFalse(organization.list(HEADER).getLast().getCanDelete());
  }

  /** 来源指向一个有父节点的部门，或部门树不连通，都不能取得全局权限。 */
  @Test
  @DisplayName("TC-R11 可信根必须无上级且覆盖完整组织")
  void R11_rejectDisconnectedOrMisplacedRoot() {
    assertTrue(organization.list(HEADER).getFirst().getCanEdit());
    when(departments.countByDeletedFalse()).thenReturn(3L);
    assertFalse(organization.list(HEADER).getFirst().getCanEdit());
    when(sources.findByKindAndSourceKey(ImportSourceEntity.Kind.ORGANIZATION, "总公司"))
        .thenReturn(Optional.of(ImportSourceEntity.organization("总公司", 1, "hash", "{}", child)));
    when(departments.subtreeIds(2L)).thenReturn(List.of(2L));
    when(departments.countByDeletedFalse()).thenReturn(1L);
    assertFalse(scope.isGlobal(new CurrentIdentity(2L, "target", 2L)));
  }
}
