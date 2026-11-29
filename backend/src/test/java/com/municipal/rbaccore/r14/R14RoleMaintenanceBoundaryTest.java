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
  /** 有实际读取API仍不能越过局部领导及所属范围，缺元数据不能降级为全局读取。 */
  @Test
  @DisplayName("TC-R14 structured局部角色读取拒绝低级别、缺失所属及范围外角色")
  void R14_structuredReadChecksRouteAndRole() {
    StructuredFixture f = new StructuredFixture();
    when(f.requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> f.service.checkTarget(HEADER, null, false));
    when(f.requests.operation()).thenReturn(new RequestContext.Operation("GET", "/api/roles"));
    when(f.scope.isGlobal(f.actor)).thenReturn(false);
    when(f.authority.level(f.actor)).thenReturn(1);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.checkTarget(HEADER, null, false));
    when(f.authority.level(f.actor)).thenReturn(3);
    for (DepartmentEntity owner : new DepartmentEntity[] {null, entityDepartment(9L, false)}) {
      RoleEntity damaged = entityRole(owner);
      when(f.roles.findById(9L)).thenReturn(Optional.of(damaged));
      assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.checkTarget(HEADER, 9L, false));
    }
    when(f.roles.findById(9L)).thenReturn(Optional.of(entityRole(f.owner)));
    assertDoesNotThrow(() -> f.service.checkTarget(HEADER, 9L, false));
  }

  /** 根范围读取资格不等于部门定义资格，删除墓碑也不能成为新所属。 */
  @Test
  @DisplayName("TC-R14 structured部门角色定义必须是有效管理员且所属未删除")
  void R14_structuredDefinitionIsAdministratorOnly() {
    StructuredFixture f = new StructuredFixture();
    when(f.authority.snapshot(f.actor))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 4, false));
    CreateRoleCommand command = create();
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.create(HEADER, command));
    when(f.roles.findById(9L)).thenReturn(Optional.of(entityRole(f.owner)));
    assertCode(
        "MANAGEMENT_SCOPE_DENIED", () -> f.service.patch(HEADER, 9L, new UpdateRoleCommand()));
    ReplaceRolePermissionsCommand selection = new ReplaceRolePermissionsCommand();
    selection.setIds(List.of());
    assertCode(
        "MANAGEMENT_SCOPE_DENIED", () -> f.service.replacePermissions(HEADER, 9L, selection));
    when(f.authority.snapshot(f.actor))
        .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
    f.owner.setDeleted(true);
    assertCode("RESOURCE_NOT_FOUND", () -> f.service.create(HEADER, command));
    verify(f.roles, never()).saveAndFlush(any());
  }

  /** DDD应用门禁对不一致快照重读，归属事实缺失绝不等同于全局角色。 */
  @Test
  @DisplayName("TC-R14 DDD局部读取和部门角色写入独立验证身份及有效级别")
  void R14_dddReadAndDefinitionBoundaries() {
    DddFixture f = new DddFixture();
    when(f.users.find(new User.Key(1L))).thenReturn(Optional.of(user(child, Set.of())));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.checkTarget(HEADER, null, false));
    when(f.users.find(new User.Key(1L)))
        .thenReturn(
            Optional.of(user(child, Set.of(new Role(1L, "manager", "经理", 3, true, Set.of())))));
    for (Department owner : new Department[] {null, department(9L, null, false)}) {
      when(f.roles.find(new Role.Key(9L))).thenReturn(Optional.of(role(owner)));
      assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.checkTarget(HEADER, 9L, false));
    }
    when(f.roles.find(new Role.Key(9L))).thenReturn(Optional.of(role(child)));
    assertDoesNotThrow(() -> f.service.checkTarget(HEADER, 9L, false));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> f.service.create(HEADER, create()));
    when(f.users.find(new User.Key(1L))).thenReturn(Optional.empty());
    assertCode("SESSION_INVALID", () -> f.service.checkTarget(HEADER, null, false));
    assertCode("SESSION_INVALID", () -> f.service.create(HEADER, create()));
    when(f.users.find(new User.Key(1L)))
        .thenReturn(
            Optional.of(user(root, Set.of(new Role(1L, "admin", "管理员", 5, true, Set.of())))));
    when(f.organizations.find(new Department.Key(2L)))
        .thenReturn(Optional.of(department(2L, 1L, true)));
    assertCode("RESOURCE_NOT_FOUND", () -> f.service.create(HEADER, create()));
    verify(f.roles, never()).save(any());
  }
}
