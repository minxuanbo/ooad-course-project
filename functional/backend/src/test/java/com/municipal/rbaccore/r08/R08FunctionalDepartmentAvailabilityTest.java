package com.municipal.rbaccore.r08;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.functional.department.FunctionalDepartmentRoleService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的无管理员资格和已删除部门均不能挂载角色。 */
class R08FunctionalDepartmentAvailabilityTest extends FunctionalOrganizationFixture {
  /** 无管理员资格和已删除部门均不能挂载角色。 */
  @Test
  @DisplayName("TC-R08 无管理员资格和已删除部门均不能挂载角色")
  void R08_departmentAvailability() {
    FunctionalGlobalManagementAccess access =
        new FunctionalGlobalManagementAccess(auth, requests, permissions, scope, writes);
    FunctionalDepartmentRoleService service =
        new FunctionalDepartmentRoleService(access, authority, departments, roles, users);
    base.setManagementLevel(4);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.setAvailability(HEADER, 2L, 5L, true));
    base.setManagementLevel(5);
    child.setDeleted(true);
    assertCode("RESOURCE_NOT_FOUND", () -> service.setAvailability(HEADER, 2L, 5L, true));
    verify(roles, never()).findById(any());
  }
}
