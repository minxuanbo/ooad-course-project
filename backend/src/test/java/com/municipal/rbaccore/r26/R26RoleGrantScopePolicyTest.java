package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对可授角色、权限子集及目标归属。 */
class R26RoleGrantScopePolicyTest extends AuthorizationFactsFixture {
  /** 整体替换只核对候选权限的应用，授予角色时仍须检查完整权限子集。 */
  @Test
  @DisplayName("TC-R26 可替换目录外的原授权，但不能选入目录外权限或授予含该权限的角色")
  void R26_replacesOldGrantsButRejectsUnknownCandidatesAndAssignments() {
    Permission local = permission(1L, rbac, Set.of());
    Permission foreign = permission(2L, other, Set.of());
    Role role = new Role(1L, "custom", "自定义", null, true, Set.of(foreign));
    Role changed =
        role.replacePermissions(
            Set.of(local), new Permission.Selection(List.of(1L)), Set.of("rbac"));
    assertEquals(Set.of(local), changed.permissions());
    assertEquals(Set.of(foreign), role.permissions());
    assertThrows(
        DomainRuleViolation.class,
        () ->
            changed.replacePermissions(
                Set.of(foreign), new Permission.Selection(List.of(2L)), Set.of("rbac")));
    assertFalse(RoleAssignmentPolicy.canAssign(role, 5, true, Set.of(1L, 2L)));
    Role empty = Role.custom(" custom ", " 角色 ", false);
    assertFalse(empty.enabled());
    assertEquals("custom", empty.code());
    assertEquals(
        Set.of(local),
        empty
            .replacePermissions(
                Set.of(local), new Permission.Selection(List.of(1L)), Set.of("rbac"))
            .permissions());
    AuthorizationFacts.AssignableRoleCriteria criteria =
        new AuthorizationFacts.AssignableRoleCriteria(5, true, Set.of(1L), null, 1, 20);
    assertEquals(Set.of("rbac"), criteria.systemCodes());
    assertThrows(
        UnsupportedOperationException.class, () -> criteria.allowedPermissionIds().clear());
  }

  /** 已装载权限和请求必须逐个按身份匹配；空集合明确清除已有直接授权。 */
  @Test
  @DisplayName("TC-R26 角色拒绝错误权限标识并支持显式清空")
  void R26_roleReplacesOnlyTheRequestedDirectPermissions() {
    Permission old = permission(1L, rbac, Set.of());
    Permission next = permission(2L, rbac, Set.of());
    Role role = new Role(4L, "custom", "自定义", null, true, Set.of(old));

    assertThrows(
        DomainRuleViolation.class,
        () ->
            role.replacePermissions(
                Set.of(next), new Permission.Selection(List.of(3L)), Set.of("rbac")));
    assertThrows(
        DomainRuleViolation.class,
        () ->
            role.replacePermissions(
                Set.of(next), new Permission.Selection(List.of(2L, 2L)), Set.of("rbac")));
    assertEquals(Set.of(old), role.permissions());
    Role changed =
        role.replacePermissions(
            Set.of(next), new Permission.Selection(List.of(2L)), Set.of("rbac"));
    assertEquals(Set.of(next), changed.permissions());
    assertEquals(
        Set.of(),
        changed
            .replacePermissions(Set.of(), new Permission.Selection(List.of()), Set.of("rbac"))
            .permissions());
  }
}
