package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.ddd.domain.model.UserRoleAssignment;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对同一个领域对象计算锁定关联并应用实际授撤。 */
class R15UserRoleAssignmentAggregateTest {
  /** 保留超出授撤能力的旧关联，其他合法差量仍能一次完成。 */
  @Test
  @DisplayName("TC-R15 原样保留锁定角色，合法差量提交，撤销锁定项整体拒绝")
  void R15_retainsLockedRoleWhileApplyingAuthorizedChanges() {
    Department root = new Department(1L, "root", "总公司", null, Department.Type.HEADQUARTERS, false);
    Role leader = new Role(1L, "leader", "领导", Role.DEPARTMENT_MANAGER_LEVEL, true, Set.of());
    Role locked = new Role(2L, "external", "全局自定义", null, true, Set.of());
    Role ordinary = new Role(3L, "ordinary", "员工", Role.DEFAULT_LEVEL, true, Set.of());
    User operator = new User(1L, "leader", "hash", "领导", null, null, root, true, Set.of(leader));
    User target = new User(2L, "member", "hash", "员工", null, null, root, true, Set.of(locked));
    UserRoleAssignment assignment =
        new UserRoleAssignment(
            new AuthorizationFacts(operator),
            new AuthorizationFacts(target),
            new OrganizationFacts(1L, List.of(root)),
            Set.of("rbac"));

    assertEquals(List.of(2L), assignment.lockedRoleIds());
    assertEquals(
        DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE,
        assertThrows(
                DomainRuleViolation.class,
                () -> assignment.replaceWith(Set.of(ordinary), List.of(3L), RoleHierarchy.empty()))
            .rule());
    assertEquals(
        DomainRuleViolation.Rule.INVALID_ROLE_SELECTION,
        assertThrows(
                DomainRuleViolation.class,
                () ->
                    assignment.replaceWith(
                        Set.of(locked, ordinary), List.of(2L, 4L), RoleHierarchy.empty()))
            .rule());
    assertEquals(
        Set.of(locked, ordinary),
        assignment
            .replaceWith(Set.of(locked, ordinary), List.of(2L, 3L), RoleHierarchy.empty())
            .roles());
    assertEquals(Set.of(locked), target.roles());
  }
}
