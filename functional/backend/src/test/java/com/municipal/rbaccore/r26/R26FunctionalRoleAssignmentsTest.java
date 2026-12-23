package com.municipal.rbaccore.r26;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Eligibility;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Status;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 确认函数式授撤只决定实际差量和拒绝原因。 */
class R26FunctionalRoleAssignmentsTest {

  /** 保留不可改项并允许新增和撤回各自已授权的变化。 */
  @Test
  @DisplayName("TC-R26 函数式授撤按实际差量保留锁定角色")
  void R26_KeepsUntouchedLockedRoles() {
    RoleAssignments.Plan change = RoleAssignments.decide(new RoleAssignments.Proposal(Set.of(1L, 2L), Set.of(1L, 3L), Map.of(
        1L, new Eligibility(false, false), 2L, new Eligibility(false, true),
        3L, new Eligibility(true, false))));

    assertThat(change.status()).isEqualTo(Status.ACCEPTED);
    assertThat(change.added()).containsExactly(3L);
    assertThat(change.removed()).containsExactly(2L);
    assertThatThrownBy(() -> change.removed().clear()).isInstanceOf(UnsupportedOperationException.class);
  }

  /** 明确区分旧快照、未知编号和无权撤回。 */
  @Test
  @DisplayName("TC-R26 函数式授撤拒绝未知、越权和过期快照")
  void R26_InvalidRequestsCannotProducePartialChanges() {
    Map<Long, Eligibility> facts = Map.of(1L, new Eligibility(false, false));
    RoleAssignments.Plan unknown = RoleAssignments.decide(new RoleAssignments.Proposal(Set.of(1L), Set.of(7L), facts));
    RoleAssignments.Plan revoke = RoleAssignments.decide(new RoleAssignments.Proposal(Set.of(1L), Set.of(), facts));
    assertThat(unknown.status()).isEqualTo(Status.UNKNOWN_ROLE);
    assertThat(revoke.status()).isEqualTo(Status.OUT_OF_SCOPE);
    assertThat(unknown.added()).isEmpty();
    assertThat(revoke.removed()).isEmpty();
    assertThat(RoleAssignments.stale(Set.of(1L), Set.of(2L))).isTrue();
    assertThat(RoleAssignments.stale(Set.of(1L), null)).isFalse();
  }

  /** 部门挂载、历史归属、内置级别和全局资格来自锁后上下文。 */
  @Test
  @DisplayName("TC-R26 函数式部门委派使用节点配置和操作者级别")
  void R26_DelegationRespectsCurrentNodeAndLevel() {
    RoleAssignments.Delegation manager =
        new RoleAssignments.Delegation(3, false, 10L, Set.of(10L, 11L), Set.of(10L, 11L, 12L));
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
        new RoleAssignments.Delegation(5, true, 10L, Set.of(), Set.of()), null, true, null)).isTrue();
  }
}
