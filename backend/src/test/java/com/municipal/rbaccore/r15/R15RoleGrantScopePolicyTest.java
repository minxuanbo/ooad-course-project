package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对可授角色、权限子集及目标归属。 */
class R15RoleGrantScopePolicyTest extends AuthorizationFactsFixture {
  /** 共享角色不能静默丢弃未知应用项，兼容入口也须执行同一子集检查。 */
  @Test
  @DisplayName("TC-R15 默认RBAC选权拒绝未知系统的既有权限与待分配角色")
  void R15_roleSelectionRejectsUnknownApplications() {
    Permission local = permission(1L, rbac, Set.of());
    Permission foreign = permission(2L, other, Set.of());
    Role role = new Role(1L, "custom", "自定义", null, true, Set.of(foreign));
    assertThrows(
        DomainRuleViolation.class,
        () ->
            role.replacePermissions(
                Set.of(local), new Permission.Selection(List.of(1L)), Set.of("rbac")));
    assertEquals(Set.of(foreign), role.permissions());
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
  @DisplayName("TC-R15 角色拒绝错误权限标识并支持显式清空")
  void R15_roleReplacesOnlyTheRequestedDirectPermissions() {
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
