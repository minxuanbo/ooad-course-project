package com.municipal.rbaccore.r14;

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
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对角色查询和维护资格。 */
class R14RoleMaintenanceBoundaryTest extends RoleBoundaryFixture {
  private static final String SELECTED_PERMISSIONS = "/api/roles/{id}/permissions";

  /** 结构化角色读取使用当前API授权，组织归属和管理级别留给写入资格判断。 */
  @Test
  @DisplayName("TC-R14 Structured 角色读取独立判断实际授权与对象存在")
  void R14_structuredReadChecksRouteAndRole() {
    StructuredFixture f = new StructuredFixture();
    when(f.requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> f.service.checkTarget(HEADER, null, false));
    RequestContext.Operation operation =
        new RequestContext.Operation("GET", SELECTED_PERMISSIONS);
    when(f.requests.operation()).thenReturn(operation);
    when(f.effective.allows(f.actor.id(), operation.method(), operation.template())).thenReturn(false);
    assertCode("PERMISSION_DENIED", () -> f.service.checkTarget(HEADER, 9L, false));
    verifyNoInteractions(f.roles);
    when(f.effective.allows(f.actor.id(), operation.method(), operation.template())).thenReturn(true);
    assertDoesNotThrow(() -> f.service.checkTarget(HEADER, 9L, false));
    assertCode("RESOURCE_NOT_FOUND", () -> f.service.selected(HEADER, 9L));
    when(f.roles.findById(9L)).thenReturn(Optional.of(entityRole(entityDepartment(9L, false))));
    assertDoesNotThrow(() -> f.service.selected(HEADER, 9L));
    verifyNoInteractions(f.scope, f.authority);
  }

  /** 根范围读取资格不等于共享角色定义资格，创建不读取历史所属节点。 */
  @Test
  @DisplayName("TC-R14 Structured部门角色写入只鉴权一次并核查当前五级")
  void R14_structuredDefinitionIsAdministratorOnly() {
    StructuredFixture f = new StructuredFixture();
    when(f.authority.level(f.actor)).thenReturn(4);
    CreateRoleCommand command = create();
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.create(HEADER, command));
    when(f.roles.findById(9L)).thenReturn(Optional.of(entityRole(f.owner)));
    assertCode(
        "MANAGEMENT_SCOPE_DENIED", () -> f.service.patch(HEADER, 9L, new UpdateRoleCommand()));
    ReplaceRolePermissionsCommand selection = new ReplaceRolePermissionsCommand();
    selection.setIds(List.of());
    assertCode(
        "MANAGEMENT_SCOPE_DENIED", () -> f.service.replacePermissions(HEADER, 9L, selection));
    when(f.authority.level(f.actor)).thenReturn(5);
    when(f.roles.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    assertNull(f.service.create(HEADER, command).getOwnerDepartmentId());
    verify(f.roles).saveAndFlush(any());
    verifyNoInteractions(f.departments);
    verify(f.auth, times(4)).require(HEADER);
    verify(f.scope, times(4)).isGlobal(f.actor);
    verify(f.authority, times(4)).level(f.actor);
  }

  /** DDD读取按实际API检查角色存在，定义部门角色仍重读当前管理员资格。 */
  @Test
  @DisplayName("TC-R14 DDD 角色读取和定义独立验证实际权限与管理员资格")
  void R14_dddReadAndDefinitionBoundaries() {
    DddFixture f = new DddFixture();
    assertDoesNotThrow(() -> f.service.checkTarget(HEADER, 9L, false));
    assertCode("RESOURCE_NOT_FOUND", () -> f.service.selected(HEADER, 9L));
    when(f.roles.find(new Role.Key(9L))).thenReturn(Optional.of(role(department(9L, 1L, false))));
    assertDoesNotThrow(() -> f.service.selected(HEADER, 9L));
    verifyNoInteractions(f.users, f.organizations);
    clearInvocations(f.requests);
    when(f.users.find(new User.Key(1L))).thenReturn(Optional.of(user(child, Set.of())));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.create(HEADER, create()));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.patch(HEADER, 9L, new UpdateRoleCommand()));
    ReplaceRolePermissionsCommand selection = new ReplaceRolePermissionsCommand();
    selection.setIds(List.of());
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.replacePermissions(HEADER, 9L, selection));
    when(f.users.find(new User.Key(1L))).thenReturn(Optional.empty());
    assertCode("SESSION_INVALID", () -> f.service.create(HEADER, create()));
    when(f.users.find(new User.Key(1L)))
        .thenReturn(
            Optional.of(user(root, Set.of(new Role(1L, "admin", "管理员", 5, true, Set.of())))));
    when(f.roles.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    assertNull(f.service.create(HEADER, create()).getOwnerDepartmentId());
    verify(f.roles).save(any());
    verify(f.organizations, never()).find(any());
    verify(f.requests, times(5)).require(HEADER);
  }
}
