package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.role.ReplaceRolePermissionsCommand;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.role.StructuredRoleService;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.StructuredOrganizationFixture;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 核对可授角色、权限子集及目标归属。 */
class R15StructuredPersonnelRoleBoundaryTest extends StructuredOrganizationFixture {
  /** 同级和本人保护应在候选读取及写入锁后继续生效。 */
  @Test
  @DisplayName("TC-R15 人员候选和角色替换执行同级保护，后台调用缺操作元数据拒绝")
  void R15_personnelGuardsAndMissingOperationFailClosed() {
    Fixture f = new Fixture();
    assertCode(
        "MANAGEMENT_SCOPE_DENIED",
        () -> f.userService.assignableRoles(HEADER, 2L, new AssignableRoleQuery()));
    ReplaceUserRolesCommand command = new ReplaceUserRolesCommand();
    command.setIds(List.of());
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.userService.replaceRoles(HEADER, 2L, command));
    when(f.requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> f.userService.checkTarget(HEADER, null, false));
    StructuredGlobalManagementAccess access =
        new StructuredGlobalManagementAccess(f.auth, f.requests, f.permissions, f.scope, f.guard);
    assertCode("SESSION_INVALID", () -> access.require(HEADER));
    Fixture missingScope = new Fixture();
    when(missingScope.scope.allowedIds(missingScope.actor)).thenReturn(List.of(1L));
    when(missingScope.departments.existsById(2L)).thenReturn(true);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> missingScope.userService.roles(HEADER, 2L));
  }

  /** 保存真值不可静默清掉外目录授权，停用系统权限不可新授。 */
  @Test
  @DisplayName("TC-R15 角色写入和锁定项保留未知应用及停用系统的边界")
  void R15_roleApplicationBoundariesAreExplicit() {
    Fixture f = new Fixture();
    StructuredGlobalManagementAccess access = mock(StructuredGlobalManagementAccess.class);
    doAnswer(invocation -> ((java.util.function.Supplier<?>) invocation.getArgument(1)).get())
        .when(access)
        .write(any(), any());
    PermissionJpaRepository permissions = mock(PermissionJpaRepository.class);
    StructuredRoleService service =
        new StructuredRoleService(
            () -> Set.of("rbac"),
            f.roles,
            permissions,
            access,
            f.auth,
            f.permissions,
            f.requests,
            f.scope,
            f.authority,
            f.departments);
    RoleEntity role = new RoleEntity("sample", "样例");
    ApplicationSystemEntity foreign = application(9L, "foreign", true);
    PermissionEntity outside = permission(9L, foreign);
    role.grantPermission(outside);
    when(f.roles.findById(1L)).thenReturn(Optional.of(role));
    ReplaceRolePermissionsCommand command = new ReplaceRolePermissionsCommand();
    command.setIds(List.of(9L));
    assertCode("INVALID_ARGUMENT", () -> service.replacePermissions(HEADER, 1L, command));
    role.revokePermission(outside);
    when(permissions.findAllById(command.getIds())).thenReturn(List.of(outside));
    assertCode("INVALID_ARGUMENT", () -> service.replacePermissions(HEADER, 1L, command));
    PermissionEntity inactiveSystem = permission(10L, application(10L, "rbac", false));
    when(permissions.findAllById(command.getIds())).thenReturn(List.of(inactiveSystem));
    assertCode("INVALID_ARGUMENT", () -> service.replacePermissions(HEADER, 1L, command));
    verify(f.roles, never()).saveAndFlush(any());

    when(f.authority.canManage(any(StructuredPersonnelAuthority.AuthoritySnapshot.class), any()))
        .thenReturn(true);
    when(f.authority.snapshot(f.actor))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
    ReflectionTestUtils.setField(role, "id", 1L);
    f.target.assignRole(role);
    role.grantPermission(outside);
    assertEquals(List.of(1L), f.userService.roles(HEADER, 2L).getLockedRoleIds());
    role.revokePermission(outside);
    role.grantPermission(inactiveSystem);
    assertTrue(f.userService.roles(HEADER, 2L).getLockedRoleIds().isEmpty());
  }
}
