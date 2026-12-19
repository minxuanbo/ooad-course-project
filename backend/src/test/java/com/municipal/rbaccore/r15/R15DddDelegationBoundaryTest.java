package com.municipal.rbaccore.r15;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.ddd.domain.model.UserRoleAssignment;
import com.municipal.rbaccore.service.ddd.domain.model.policy.RoleAssignmentPolicy;
import com.municipal.rbaccore.shared.DddDelegationFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证 DDD 按任职节点、人员范围与目录身份保护人员授撤。 */
class R15DddDelegationBoundaryTest extends DddDelegationFixture {
  /** 授予和撤回只在目标任职节点同时满足配置与管理范围时才可执行。 */
  @Test
  @DisplayName("TC-R15 区分启停、显式节点设置、历史归属与实际管理范围")
  void R15_respectsCurrentNodeAndScope() {
    Role allowed =
        new Role(
            5L,
            "LOCAL",
            "部门角色",
            null,
            true,
            Set.of(),
            Role.Type.DEPARTMENT_CUSTOM,
            root,
            null,
            Map.of(2L, true));
    Role forbidden =
        new Role(
            6L,
            "LOCK",
            "已锁定",
            null,
            true,
            Set.of(),
            Role.Type.DEPARTMENT_CUSTOM,
            root,
            null,
            Map.of(2L, false));
    Set<Long> ancestors = Set.of(1L, 2L);
    assertThat(forbidden.applicable(null, ancestors)).isTrue();
    assertThat(assignable(allowed, Set.of(2L))).isTrue();
    assertThat(assignable(allowed.revise(null, false), Set.of(2L))).isFalse();
    assertThat(assignable(forbidden, Set.of(2L))).isFalse();
    assertThat(assignable(allowed, Set.of(3L))).isFalse();
    assertThat(
            RoleAssignmentPolicy.canRemove(
                forbidden, 3, false, Set.of(), Set.of("rbac"), Set.of(2L), ancestors, 2L))
        .isFalse();
  }

  /** 同一名三级操作者在不同管理范围下尝试授予。 */
  private boolean assignable(Role role, Set<Long> manageable) {
    return RoleAssignmentPolicy.canAssign(
        role, 3, false, Set.of(), Set.of("rbac"), manageable, Set.of(1L, 2L), 2L);
  }

  /** 禁止给自己改角色，合法目标也不允许不一致的角色快照。 */
  @Test
  @DisplayName("TC-R15 保护本人，拒绝同一角色编号的多份冲突定义")
  void R15_rejectsSelfEditAndRepeatedRoleIdentity() {
    AuthorizationFacts operator = new AuthorizationFacts(actor);
    UserRoleAssignment self =
        new UserRoleAssignment(operator, operator, organization, Set.of("rbac"));
    assertThat(assertThrows(DomainRuleViolation.class, self::requireEditable).rule())
        .isEqualTo(DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE);
    UserRoleAssignment change =
        new UserRoleAssignment(
            operator, new AuthorizationFacts(employee), organization, Set.of("rbac"));
    Set<Role> duplicates = Set.of(manager, manager.revise("旧名", null));
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> change.replaceWith(duplicates, List.of(1L), RoleHierarchy.empty()))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_ROLE_SELECTION);
    assertThat(employee.roles()).isEmpty();
  }
}
