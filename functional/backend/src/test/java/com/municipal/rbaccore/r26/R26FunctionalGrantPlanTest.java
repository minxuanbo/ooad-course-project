package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.PermissionAssignments.Permission;
import com.municipal.rbaccore.service.functional.core.RoleAccess.Scope;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Delegation;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Proposal;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Role;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Status;
import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 授撤决策只消耗锁后的事实，不读取仓储。 */
class R26FunctionalGrantPlanTest {
  private final Delegation leader = new Delegation(3, false, 10L, Set.of(10L), Set.of(10L));
  private final Permission read = new Permission(51L, "books", true, false);

  /** 目标部门开放自定义角色，停用外部应用的权限仍然计入计划。 */
  private Role attached(Set<Permission> permissions) {
    return new Role(null, true, new Scope(true, false, null, Map.of(10L, true)), permissions);
  }

  /** 普通 Java 事实即可判定资格，修改调用端数据不污染已经冻结的证据。 */
  @Test
  @DisplayName("TC-R26 保留不可改的 7，撤回 9 并新增 12，重复计算得到同一计划")
  void R26_snapshot() {
    Set<Long> current = new HashSet<>(Set.of(7L, 9L));
    Set<Long> wanted = new HashSet<>(Set.of(7L, 12L));
    Set<Permission> grants = new HashSet<>(Set.of(read));
    Set<Long> own = new HashSet<>(Set.of(51L));
    Map<Long, Role> roles = new HashMap<>();
    roles.put(7L, new Role(5, false, new Scope(true, false, null, Map.of()), Set.of()));
    roles.put(9L, attached(grants));
    roles.put(12L, attached(grants));
    Proposal proposal = new Proposal(current, wanted, leader, roles, own, Set.of("books"));
    current.clear();
    wanted.clear();
    roles.clear();
    grants.clear();
    own.clear();
    RoleAssignments.Plan result = RoleAssignments.decide(proposal);
    assertEquals(Status.ACCEPTED, result.status());
    assertEquals(Set.of(12L), result.added());
    assertEquals(Set.of(9L), result.removed());
    assertEquals(Set.of(read), proposal.roles().get(9L).permissions());
    assertThrows(UnsupportedOperationException.class, () -> result.added().clear());
    assertEquals(result, RoleAssignments.decide(proposal));
  }

  /** 无权撤回时不能只执行增加，未知角色又优先于授权上限。 */
  @Test
  @DisplayName("TC-R26 缺少 9 的父链计划权限时整批拒绝，未知角色优先")
  void R26_noPartialPlan() {
    Map<Long, Role> roles = Map.of(9L, attached(Set.of(read)), 12L, attached(Set.of()));
    Set<Long> current = Set.of(7L, 9L);
    Proposal proposal = new Proposal(current, Set.of(7L, 12L), leader, roles, Set.of(), Set.of("books"));
    assertEquals(new RoleAssignments.Plan(Set.of(), Set.of(), Status.CANNOT_REVOKE),
        RoleAssignments.decide(proposal));
    Proposal unknown = new Proposal(current, Set.of(2L), leader, roles, Set.of(), Set.of("books"));
    assertEquals(new RoleAssignments.Plan(Set.of(), Set.of(), Status.UNKNOWN_ROLE),
        RoleAssignments.decide(unknown));
  }
}
