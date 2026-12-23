package com.municipal.rbaccore.r25;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ConstraintRules;
import com.municipal.rbaccore.service.functional.core.RoleInheritance;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 直接验证函数式 RBAC2 的两类关系及具体规则。 */
class R25FunctionalConstraintRulesTest {

  /** 基数只约束参加者，共现对未参加者放行，互斥区分单项与多项。 */
  @Test
  @DisplayName("TC-R25 函数式规则按组内计数和触发集处理边界")
  void R25_StandardRuleBoundaries() {
    Definition cardinality = new Definition("基数", Relation.USER_ROLE, "CARDINALITY",
        List.of(1L, 2L, 3L), List.of(), 2, 2);
    assertThat(ConstraintRules.permitsCardinality(cardinality, Set.of())).isTrue();
    assertThat(ConstraintRules.permitsCardinality(cardinality, Set.of(1L))).isFalse();
    assertThat(ConstraintRules.permitsCardinality(cardinality, Set.of(1L, 2L))).isTrue();
    assertThat(ConstraintRules.permitsCardinality(cardinality, Set.of(1L, 2L, 3L))).isFalse();

    Definition mutex = new Definition("互斥", Relation.USER_ROLE, "MUTEX",
        List.of(1L, 2L), List.of(), null, null);
    assertThat(ConstraintRules.permitsMutex(mutex, Set.of(1L, 3L))).isTrue();
    assertThat(ConstraintRules.permitsMutex(mutex, Set.of(1L, 2L))).isFalse();

    Definition corequisite = new Definition("共现", Relation.ROLE_PERMISSION, "COREQUISITE",
        List.of(11L), List.of(12L, 13L), null, null);
    assertThat(ConstraintRules.permitsCorequisite(corequisite, Set.of(12L))).isTrue();
    assertThat(ConstraintRules.permitsCorequisite(corequisite, Set.of(11L, 12L))).isFalse();
    assertThat(ConstraintRules.permitsCorequisite(corequisite, Set.of(11L, 12L, 13L))).isTrue();
  }

  /** 相同来源只计一次，排第一的失败规则与主体具有稳定顺序。 */
  @Test
  @DisplayName("TC-R25 两向配置闭包按规则顺序识别继承后的冲突")
  void R25_FirstViolationUsesConfiguredRoleAndPermissionEdges() {
    RoleInheritance graph = new RoleInheritance(
        Map.of(1L, Set.of(2L, 3L), 2L, Set.of(4L), 3L, Set.of(4L)));
    Definition role = new Definition("角色互斥", Relation.USER_ROLE, "MUTEX",
        List.of(1L, 4L), List.of(), null, null);
    Definition permission = new Definition("权限共现", Relation.ROLE_PERMISSION, "COREQUISITE",
        List.of(41L), List.of(42L), null, null);
    Map<Long, Set<Long>> grants = Map.of(1L, Set.of(), 2L, Set.of(), 3L, Set.of(), 4L, Set.of(41L));
    ConstraintRules.Check roleCheck = new ConstraintRules.Check(role, ConstraintRules::permitsMutex);
    ConstraintRules.Check permissionCheck =
        new ConstraintRules.Check(permission, ConstraintRules::permitsCorequisite);

    assertThat(ConstraintRules.firstViolation(List.of(roleCheck, permissionCheck), graph,
        Map.of(9L, Set.of(1L), 7L, Set.of(1L)), grants))
        .contains(new ConstraintRules.Violation(role, 7L, Map.of(1L, Set.of(1L, 2L, 3L, 4L))));
    assertThat(ConstraintRules.firstViolation(List.of(permissionCheck), graph,
        Map.of(), grants)).contains(new ConstraintRules.Violation(permission, 1L, grants));
    assertThat(ConstraintRules.firstViolation(List.of(roleCheck), graph, Map.of(9L, Set.of(4L)), Map.of()))
        .isEmpty();
  }
}
