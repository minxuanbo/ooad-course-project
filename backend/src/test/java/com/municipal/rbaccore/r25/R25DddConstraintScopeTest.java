package com.municipal.rbaccore.r25;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintMemberships;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRule.Scope;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.StandardConstraintTypes;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 领域约束只筛选授权主体，不能删去参与判定的继承项。 */
class R25DddConstraintScopeTest {

  /** 全部、指定和排除均按角色本身匹配，关联的父角色即使被排除也贡献权限。 */
  @Test
  @DisplayName("TC-R25 领域规则筛选适用角色并检查完整权限")
  void R25_RoleSelectionKeepsTheCompleteParentChain() {
    ConstraintMemberships grants = new ConstraintMemberships(Map.of(),
        Map.of(1L, Set.of(10L, 11L), 2L, Set.of()), Map.of(2L, Set.of(1L)), Map.of(), Map.of());
    StandardConstraintTypes.Mutex mutex = new StandardConstraintTypes.Mutex();
    assertThat(grants.violation(mutex(Scope.ALL, List.of()), mutex)).isPresent();
    assertThat(grants.violation(mutex(Scope.INCLUDE, List.of(2L)), mutex)).contains(2L);
    assertThat(grants.violation(mutex(Scope.EXCLUDE, List.of(1L)), mutex)).contains(2L);
    assertThat(grants.violation(mutex(Scope.EXCLUDE, List.of(1L, 2L)), mutex)).isEmpty();
  }

  /** 复用相同的互斥成员，只有被检查的角色随选择变化。 */
  private ConstraintRule mutex(Scope scope, List<Long> ids) {
    return new ConstraintRule(1L, "权限互斥", ConstraintRule.Relation.ROLE_PERMISSION,
        "MUTEX", List.of(10L, 11L), List.of(), null, null, scope, ids);
  }

  /** 按当前部门重新解析下级，零命中不参与基数；空部门也不得被静默移除。 */
  @Test
  @DisplayName("TC-R25 领域规则在部门及其下级按员工校验基数")
  void R25_DepartmentSelectionUsesCurrentMemberships() {
    ConstraintRule rule = new ConstraintRule(1L, "职责组合", ConstraintRule.Relation.USER_ROLE,
        "CARDINALITY", List.of(2L, 3L), List.of(), 2, 2, Scope.DEPARTMENT, List.of(20L, 30L, 40L));
    StandardConstraintTypes.Cardinality type = new StandardConstraintTypes.Cardinality();
    Map<Long, Long> parents = Map.of(10L, 0L, 20L, 10L, 30L, 20L, 40L, 10L, 50L, 30L);
    Map<Long, Set<Long>> assigned = Map.of(7L, Set.of(2L), 8L, Set.of());
    ConstraintMemberships outside = new ConstraintMemberships(
        assigned, Map.of(), Map.of(), Map.of(7L, 10L, 8L, 20L), parents);
    assertThat(outside.violation(rule, type)).isEmpty();
    for (Long destination : List.of(20L, 30L, 40L, 50L)) {
      ConstraintMemberships moved = new ConstraintMemberships(
          assigned, Map.of(), Map.of(), Map.of(7L, destination, 8L, 20L), parents);
      assertThat(moved.violation(rule, type)).contains(7L);
    }
    ConstraintMemberships missing = new ConstraintMemberships(
        Map.of(), Map.of(), Map.of(), Map.of(), Map.of(20L, 0L));
    assertThatThrownBy(() -> missing.violation(rule, type))
        .isInstanceOfSatisfying(DomainRuleViolation.class, error ->
            assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.CONSTRAINT_SCOPE_IN_USE));
  }
}
