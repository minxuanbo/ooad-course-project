package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.role.ReplaceRolePermissionsCommand;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.role.StructuredRoleService;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.StructuredOrganizationFixture;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 核对可授角色、权限子集及目标归属。 */
class R26StructuredPersonnelRoleBoundaryTest extends StructuredOrganizationFixture {
  /** 同级和本人保护应在候选读取及写入锁后继续生效。 */
  @Test
  @DisplayName("TC-R26 人员候选和角色替换执行同级保护，后台调用缺操作元数据拒绝")
  void R26_personnelGuardsAndMissingOperationFailClosed() {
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
  }

  /** 替换只校验本次所选权限，人员授撤仍按完整角色判断锁定项。 */
  @Test
  @DisplayName("TC-R26 可清空旧权限，未知应用和停用管理端的权限不可选入")
  void R26_roleApplicationBoundariesAreExplicit() {
    Fixture f = new Fixture();
    StructuredGlobalManagementAccess access = mock(StructuredGlobalManagementAccess.class);
    doAnswer(invocation -> invocation.<Function<CurrentIdentity, ?>>getArgument(1).apply(f.actor))
        .when(access)
        .writeAsActor(any(), any());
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
            f.authority,
            f.departments,
            mock(ApplicationPermissionCatalog.class));
    RoleEntity role = new RoleEntity("sample", "样例");
    ApplicationSystemEntity foreign = application(9L, "foreign", true);
    PermissionEntity outside = permission(9L, foreign);
    role.grantPermission(outside);
    when(f.roles.findById(1L)).thenReturn(Optional.of(role));
    ReplaceRolePermissionsCommand command = new ReplaceRolePermissionsCommand();
    ReflectionTestUtils.setField(role, "id", 1L);
    command.setIds(List.of());
    service.replacePermissions(HEADER, 1L, command);
    assertTrue(role.getPermissions().isEmpty());

    command.setIds(List.of(9L));
    when(permissions.findAllById(command.getIds())).thenReturn(List.of(outside));
    assertCode("INVALID_ARGUMENT", () -> service.replacePermissions(HEADER, 1L, command));
    PermissionEntity inactiveSystem = permission(10L, application(10L, "rbac", false));
    command.setIds(List.of(10L));
    when(permissions.findAllById(command.getIds())).thenReturn(List.of(inactiveSystem));
    assertCode("INVALID_ARGUMENT", () -> service.replacePermissions(HEADER, 1L, command));
    verify(f.roles).saveAndFlush(role);

    when(f.authority.canManage(any(StructuredPersonnelAuthority.AuthoritySnapshot.class), any()))
        .thenReturn(true);
    when(f.authority.snapshot(f.actor))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
    f.target.assignRole(role);
    role.grantPermission(outside);
    assertEquals(List.of(1L), f.userService.roles(HEADER, 2L).getLockedRoleIds());
    role.revokePermission(outside);
    role.grantPermission(inactiveSystem);
    assertTrue(f.userService.roles(HEADER, 2L).getLockedRoleIds().isEmpty());
  }
}
