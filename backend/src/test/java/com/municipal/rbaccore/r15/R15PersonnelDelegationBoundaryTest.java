package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.service.functional.department.FunctionalDepartmentRoleService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.port.department.DepartmentRoleUseCase;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.department.StructuredDepartmentRoleService;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 已有角色能否撤回，取决于管理范围、明确委派与完整父链权限。 */
class R15PersonnelDelegationBoundaryTest extends FunctionalOrganizationFixture {
  private static final String USER_ROLES = "/api/users/{id}/roles";

  /** 同一人有基础管理级别也不得给自己改角色，缺实际请求时提前拒绝。 */
  @Test
  @DisplayName("TC-R15 函数式人员候选和整组替换都保护非管理员本人")
  void R15_protectSelfAndRejectMissingOperation() {
    when(requests.operation())
        .thenReturn(new RequestContext.Operation("PUT", USER_ROLES));
    base.setManagementLevel(3);
    assertCode(
        "MANAGEMENT_SCOPE_DENIED",
        () -> personnel.assignableRoles(HEADER, 1L, new AssignableRoleQuery()));
    ReplaceUserRolesCommand clear = new ReplaceUserRolesCommand();
    clear.setIds(List.of());
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> personnel.replaceRoles(HEADER, 1L, clear));
    assertEquals(Set.of(base), operator.getRoles());
    when(requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> personnel.checkTarget(HEADER, 2L, true));
    verify(users, never()).saveAndFlush(any());
  }

  /** 基础角色只看级别，可信根管理员撤回自定义角色无需本部门挂载。 */
  @Test
  @DisplayName("TC-R15 函数式授权分别处理基础级别与自定义角色委派")
  void R15_distinguishBuiltInLevelAndCustomDelegation() {
    RoleEntity junior = new RoleEntity("junior", "基层管理者");
    ReflectionTestUtils.setField(junior, "id", 7L);
    junior.setManagementLevel(2);
    RoleEntity custom = new RoleEntity("business", "业务角色");
    ReflectionTestUtils.setField(custom, "id", 8L);
    target.assignRole(junior);
    target.assignRole(custom);
    assertEquals(List.of(), personnel.roles(HEADER, 2L).getLockedRoleIds());
    base.setManagementLevel(3);
    assertEquals(List.of(8L), personnel.roles(HEADER, 2L).getLockedRoleIds());
    custom.setDepartmentRule(2L, true);
    assertEquals(List.of(), personnel.roles(HEADER, 2L).getLockedRoleIds());
  }

  /** 停用父角色不贡献越权权限，重新启用后锁定，显式拒绝独立生效。 */
  @Test
  @DisplayName("TC-R15 部门委派按启用父链计算撤回资格")
  void R15_inheritedPermissionsAndExplicitDenialLockAssignments() {
    Fixture structured = new Fixture();
    when(structured.authority.snapshot(structured.actor))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 3, false));
    when(structured.authority.canManage(
            any(StructuredPersonnelAuthority.AuthoritySnapshot.class), eq(structured.target)))
        .thenReturn(true);
    base.setManagementLevel(3);
    RoleEntity childRole = new RoleEntity("delegated", "委派角色");
    ReflectionTestUtils.setField(childRole, "id", 9L);
    RoleEntity parent = new RoleEntity("outside", "父角色");
    ReflectionTestUtils.setField(parent, "id", 10L);
    parent.grantPermission(permission(99L, application(1L, "rbac", true)));
    childRole.replaceParents(List.of(parent));
    structured.target.assignRole(childRole);
    target.assignRole(childRole);
    for (UserManagementUseCase service : List.of(structured.userService, personnel)) {
      childRole.setDepartmentRule(2L, true);
      parent.setEnabled(true);
      assertEquals(List.of(9L), service.roles(HEADER, 2L).getLockedRoleIds());
      parent.setEnabled(false);
      assertEquals(List.of(), service.roles(HEADER, 2L).getLockedRoleIds());
      childRole.setDepartmentRule(2L, false);
      assertEquals(List.of(9L), service.roles(HEADER, 2L).getLockedRoleIds());
    }

    childRole.setDepartmentRule(2L, true);
    when(structured.scope.allowedIds(structured.actor))
        .thenReturn(List.of(1L, 2L))
        .thenReturn(List.of(1L));
    ReplaceUserRolesCommand clear = new ReplaceUserRolesCommand();
    clear.setIds(List.of());
    assertCode(
        "MANAGEMENT_SCOPE_DENIED", () -> structured.userService.replaceRoles(HEADER, 2L, clear));
    assertEquals(Set.of(childRole), structured.target.getRoles());
  }

  /** 可信根直属的非五级人员仍然无权委派，管理员不得向已删除部门配置角色。 */
  @Test
  @DisplayName("TC-R15 部门角色配置拒绝缺管理员资格和已删除的目标")
  void R15_departmentConfigurationRequiresAdministratorAndActiveDepartment() {
    Fixture f = new Fixture();
    DepartmentRoleUseCase structured =
        new StructuredDepartmentRoleService(
            new StructuredGlobalManagementAccess(
                f.auth, f.requests, f.permissions, f.scope, f.guard),
            f.authority,
            f.departments,
            f.roles,
            users);
    DepartmentRoleUseCase functional =
        new FunctionalDepartmentRoleService(
            new FunctionalGlobalManagementAccess(auth, requests, permissions, scope, guard),
            authority,
            departments,
            roles,
            users);
    when(f.authority.snapshot(f.actor))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 3, false))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
    base.setManagementLevel(3);
    for (DepartmentRoleUseCase service : List.of(structured, functional)) {
      assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.setAvailability(HEADER, 2L, 9L, true));
    }
    base.setManagementLevel(5);
    f.child.setDeleted(true);
    child.setDeleted(true);
    for (DepartmentRoleUseCase service : List.of(structured, functional)) {
      assertCode("RESOURCE_NOT_FOUND", () -> service.setAvailability(HEADER, 2L, 9L, true));
    }
    verifyNoInteractions(roles, f.roles);
  }
}
