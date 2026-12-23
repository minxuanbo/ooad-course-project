package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.application.support.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.role.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.RoleBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对可读范围与写权限的独立判断。 */
class R11RoleOwnedDepartmentWriteFlagsTest extends RoleBoundaryFixture {
  private static final String DEPARTMENT_TEMPLATE = "/api/departments/{id}";

  /** 没有人员和下级仍有角色所属时，删除能力必须明确关闭。 */
  @Test
  @DisplayName("TC-R11 DDD空部门存在所属角色时不显示删除能力")
  void R11_ownedDepartmentIsNotDeletable() {
    UserRepository users = mock(UserRepository.class);
    ManagementAuthorization authorization = mock(ManagementAuthorization.class);
    when(authorization.routes(1L))
        .thenReturn(Set.of(new RbacCatalog.Route("DELETE", DEPARTMENT_TEMPLATE)));
    User admin = user(root, Set.of(new Role(1L, "admin", "管理员", 5, true, Set.of())));
    when(users.statistics(any())).thenReturn(new OrganizationFacts.Statistics(0, 0, List.of()));
    DddDepartmentView view = new DddDepartmentView(users, authorization);
    assertFalse(
        view.build(admin, new OrganizationFacts(1L, List.of(root, child), Set.of(2L)))
            .tree()
            .get(1)
            .getCanDelete());
  }
}
