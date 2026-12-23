package com.municipal.rbaccore.r15;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAccess.Scope;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证调动仅保留在原部门和目标部门均适用的角色，不按启停状态撤销。 */
class R15FunctionalTransferTest {

  /** 调动仅保留在原部门和目标部门均适用的角色，不按启停状态撤销。 */
  @Test
  @DisplayName("TC-R15 调动仅保留在原部门和目标部门均适用的角色，不按启停状态撤销")
  void R15_Transfer() {
    Map<Long, Scope> roles = Map.of(
        1L, new Scope(true, false, null, Map.of()),
        2L, new Scope(false, true, 1L, Map.of()),
        3L, new Scope(true, true, 1L, Map.of(3L, false)),
        4L, new Scope(true, true, 3L, Map.of()),
        5L, new Scope(true, true, 2L, Map.of(3L, true)));
    assertThat(RoleAccess.withdrawals(roles, 2L, Set.of(1L, 2L), 3L, Set.of(1L, 3L)))
        .containsExactlyInAnyOrder(3L, 4L);
    assertThat(RoleAccess.withdrawals(roles, 2L, Set.of(1L, 2L), 2L, Set.of(1L, 2L)))
        .containsExactly(4L);
  }
}
