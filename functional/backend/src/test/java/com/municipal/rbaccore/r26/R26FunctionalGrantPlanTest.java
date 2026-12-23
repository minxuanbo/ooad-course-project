package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Eligibility;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Proposal;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Status;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 授撤决策只消耗锁后的事实，不读取仓储。 */
class R26FunctionalGrantPlanTest {
  /** 调用端集合在计算前后发生变化均不可改变结果。 */
  @Test
  @DisplayName("TC-R26 锁后快照不可变，原样保留不可授撤角色")
  void R26_snapshot() {
    Set<Long> current = new HashSet<>(Set.of(1L, 2L));
    Set<Long> wanted = new HashSet<>(Set.of(1L, 3L));
    Map<Long, Eligibility> facts = new HashMap<>();
    facts.put(1L, new Eligibility(false, false));
    facts.put(2L, new Eligibility(false, true));
    facts.put(3L, new Eligibility(true, false));
    Proposal proposal = new Proposal(current, wanted, facts);
    current.clear();
    wanted.clear();
    facts.clear();
    RoleAssignments.Plan result = RoleAssignments.decide(proposal);
    assertEquals(Status.ACCEPTED, result.status());
    assertEquals(Set.of(3L), result.added());
    assertEquals(Set.of(2L), result.removed());
    assertThrows(UnsupportedOperationException.class, () -> result.added().clear());
    assertEquals(result, RoleAssignments.decide(proposal));
  }

  /** 未知角色先于越权拒绝，失败不产生任何可执行差量。 */
  @Test
  @DisplayName("TC-R26 未知角色与不可撤回同时出现时按顺序短路")
  void R26_noPartialPlan() {
    Proposal proposal = new Proposal(Set.of(1L), Set.of(2L), Map.of());
    assertEquals(new RoleAssignments.Plan(Set.of(), Set.of(), Status.UNKNOWN_ROLE),
        RoleAssignments.decide(proposal));
  }
}
