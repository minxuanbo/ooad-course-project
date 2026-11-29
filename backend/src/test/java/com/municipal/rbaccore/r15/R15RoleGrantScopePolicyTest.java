package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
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
    assertThrows(DomainRuleViolation.class, () -> PermissionSelectionPolicy.replace(role, Set.of(local), 1));
    assertEquals(Set.of(foreign), role.permissions());
    assertFalse(RoleAssignmentPolicy.canAssign(role, 5, true, Set.of(1L, 2L)));
    Role empty = Role.custom(" custom ", " 角色 ", false);
    assertFalse(empty.enabled());
    assertEquals("custom", empty.code());
    assertEquals(Set.of(local), PermissionSelectionPolicy.replace(empty, Set.of(local), 1).permissions());
    AuthorizationFacts.AssignableRoleCriteria criteria = new AuthorizationFacts.AssignableRoleCriteria(
        5, true, Set.of(1L), null, 1, 20);
    assertEquals(Set.of("rbac"), criteria.systemCodes());
    assertThrows(UnsupportedOperationException.class, () -> criteria.allowedPermissionIds().clear());
  }
}
