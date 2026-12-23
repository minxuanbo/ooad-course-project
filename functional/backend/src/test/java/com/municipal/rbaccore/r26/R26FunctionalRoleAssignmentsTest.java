package com.municipal.rbaccore.r26;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Action;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Reason;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Rejection;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Role;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 确认函数式授撤只决定实际差量和拒绝原因。 */
class R26FunctionalRoleAssignmentsTest {

  private final RoleAssignments.Delegation manager =
      new RoleAssignments.Delegation(3, false, 10L, Set.of(10L), Set.of(10L), Set.of(), Set.of());

  /** 停用只影响新增，不能阻止获授权人员撤回原有关系。 */
  @Test
  @DisplayName("TC-R26 保留不可改项，允许撤回停用角色并增加同级基础角色")
  void R26_KeepsUntouchedLockedRoles() {
    Role disabled = new Role(2, false, new RoleAccess.Scope(false, false, null, Map.of()), Set.of());
    Role active = new Role(3, false, new RoleAccess.Scope(true, false, null, Map.of()), Set.of());
    RoleAssignments.Plan change = RoleAssignments.decide(new RoleAssignments.Proposal(
        Set.of(1L, 2L), Set.of(1L, 3L), manager, Map.of(2L, disabled, 3L, active)));
    assertThat(change.rejection()).isEmpty();
    assertThat(change.added()).containsExactly(3L);
    assertThat(change.removed()).containsExactly(2L);
    assertThatThrownBy(() -> change.removed().clear()).isInstanceOf(UnsupportedOperationException.class);
  }

  /** 明确区分旧快照、未知编号、角色停用、部门不适用和无权撤回。 */
  @Test
  @DisplayName("TC-R26 函数式授撤拒绝未知、越权和过期快照")
  void R26_InvalidRequestsCannotProducePartialChanges() {
    Role locked = new Role(5, false, new RoleAccess.Scope(true, false, null, Map.of()), Set.of());
    Role disabled = new Role(1, false, new RoleAccess.Scope(false, false, null, Map.of()), Set.of());
    Role elsewhere = new Role(null, true, new RoleAccess.Scope(true, true, 12L, Map.of()), Set.of());
    Map<Role, Reason> failures = Map.of(locked, Reason.DELEGATION_DENIED,
        disabled, Reason.DISABLED, elsewhere, Reason.NOT_APPLICABLE);
    failures.forEach((role, reason) -> {
      RoleAssignments.Plan rejected = RoleAssignments.decide(new RoleAssignments.Proposal(
          Set.of(), Set.of(1L), manager, Map.of(1L, role)));
      assertThat(rejected).isEqualTo(new RoleAssignments.Plan(Set.of(), Set.of(),
          Optional.of(new Rejection(1L, Action.ASSIGN, reason))));
    });
    RoleAssignments.Plan revoke = RoleAssignments.decide(new RoleAssignments.Proposal(
        Set.of(1L), Set.of(), manager, Map.of(1L, locked)));
    assertThat(revoke).isEqualTo(new RoleAssignments.Plan(Set.of(), Set.of(),
        Optional.of(new Rejection(1L, Action.REVOKE, Reason.DELEGATION_DENIED))));
    assertThat(RoleAssignments.stale(Set.of(1L), Set.of(2L))).isTrue();
    assertThat(RoleAssignments.stale(Set.of(1L), null)).isFalse();
  }

  /** 部门挂载、历史归属、内置级别和全局资格来自锁后上下文。 */
  @Test
  @DisplayName("TC-R26 函数式部门委派使用节点配置和操作者级别")
  void R26_DelegationRespectsCurrentNodeAndLevel() {
    RoleAssignments.Delegation manager =
        new RoleAssignments.Delegation(3, false, 10L, Set.of(10L, 11L), Set.of(10L, 11L, 12L), Set.of(), Set.of());
    RoleAccess.Scope attached = new RoleAccess.Scope(true, false, null, Map.of(10L, true));
    RoleAccess.Scope excluded = new RoleAccess.Scope(true, true, 11L, Map.of(10L, false));
    RoleAccess.Scope legacy = new RoleAccess.Scope(true, true, 11L, Map.of());
    RoleAccess.Scope outOfScope = new RoleAccess.Scope(true, true, 12L, Map.of());
    assertThat(RoleAssignments.permitsDelegation(manager, null, true, attached)).isTrue();
    assertThat(RoleAssignments.permitsDelegation(manager, null, true, excluded)).isFalse();
    assertThat(RoleAssignments.permitsDelegation(manager, null, true, legacy)).isTrue();
    assertThat(RoleAssignments.permitsDelegation(manager, null, true, outOfScope)).isFalse();
    assertThat(RoleAssignments.permitsDelegation(manager, 3, false, null)).isTrue();
    assertThat(RoleAssignments.permitsDelegation(manager, 5, false, null)).isFalse();
    assertThat(RoleAssignments.permitsDelegation(
        new RoleAssignments.Delegation(5, true, 10L, Set.of(), Set.of(), Set.of(), Set.of()), null, true, null)).isTrue();
  }
}
