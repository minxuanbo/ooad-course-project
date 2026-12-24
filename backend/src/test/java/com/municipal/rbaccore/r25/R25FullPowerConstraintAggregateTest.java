package com.municipal.rbaccore.r25;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintMemberships;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule.Scope;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.StandardConstraintTypes;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** RBAC2 规则本身根据配置闭包表达冲突。 */
class R25FullPowerConstraintAggregateTest {

  /** 停用口径独立的配置边仍导致冲突，断开后可重新验证。 */
  @Test
  @DisplayName("TC-R25 满血规则根据父链向实际主体报告冲突")
  void R25_RuleRejectsInheritedMembershipAndAcceptsRetry() {
    ConstraintRule rule = new ConstraintRule(1L, "继承互斥", ConstraintRule.Relation.USER_ROLE,
        "MUTEX", List.of(2L, 3L), List.of(), null, null, Scope.ALL, List.of());
    StandardConstraintTypes.Mutex mutex = new StandardConstraintTypes.Mutex();
    Map<Long, Set<Long>> assigned = Map.of(7L, Set.of(2L));
    ConstraintMemberships conflict = new ConstraintMemberships(
        assigned, Map.of(), Map.of(2L, Set.of(3L)), Map.of(), Map.of());
    assertThatThrownBy(() -> rule.requireSatisfiedBy(conflict, mutex))
        .isInstanceOfSatisfying(ConstraintRule.Conflict.class, error -> {
          assertThat(error.subject()).isEqualTo(7L);
          assertThat(error.sources()).containsEntry(2L, Set.of(2L, 3L));
        });
    ConstraintMemberships resolved = new ConstraintMemberships(
        assigned, Map.of(), Map.of(), Map.of(), Map.of());
    assertThatCode(() -> rule.requireSatisfiedBy(resolved, mutex)).doesNotThrowAnyException();
  }

  /** 被排除的父角色仍然向范围内的角色贡献权限。 */
  @Test
  @DisplayName("TC-R25 满血规则按角色选择范围并保留父链贡献")
  void R25_ExcludeParentWithoutRemovingItsInheritedPermission() {
    StandardConstraintTypes.Mutex mutex = new StandardConstraintTypes.Mutex();
    ConstraintRule rule = new ConstraintRule(1L, "授权互斥", ConstraintRule.Relation.ROLE_PERMISSION,
        "MUTEX", List.of(10L, 11L), List.of(), null, null, Scope.EXCLUDE, List.of(1L));
    ConstraintMemberships administrator = new ConstraintMemberships(Map.of(),
        Map.of(1L, Set.of(10L, 11L)), Map.of(), Map.of(), Map.of());
    assertThatCode(() -> rule.requireSatisfiedBy(administrator, mutex)).doesNotThrowAnyException();
    ConstraintMemberships inherited = new ConstraintMemberships(Map.of(),
        Map.of(1L, Set.of(10L, 11L), 2L, Set.of()), Map.of(2L, Set.of(1L)), Map.of(), Map.of());
    assertThatThrownBy(() -> rule.requireSatisfiedBy(inherited, mutex))
        .isInstanceOfSatisfying(ConstraintRule.Conflict.class, error -> {
          assertThat(error.subject()).isEqualTo(2L);
          assertThat(error.sources()).containsEntry(1L, Set.of(10L, 11L));
        });
  }

  /** 范围只选择员工编号，不能将员工编号误认成约束里的角色编号。 */
  @Test
  @DisplayName("TC-R25 满血规则仅检查指定员工")
  void R25_IncludedEmployeeIsNotARole() {
    ConstraintRule rule = new ConstraintRule(1L, "员工互斥", ConstraintRule.Relation.USER_ROLE,
        "MUTEX", List.of(2L, 3L), List.of(), null, null, Scope.INCLUDE, List.of(2L));
    ConstraintMemberships selected = new ConstraintMemberships(
        Map.of(1L, Set.of(2L, 3L), 2L, Set.of(2L)), Map.of(), Map.of(), Map.of(), Map.of());
    assertThatCode(() -> rule.requireSatisfiedBy(selected, new StandardConstraintTypes.Mutex()))
        .doesNotThrowAnyException();
  }

  /** 调入下级部门触发已有共现规则，不能通过移除部门让规则失效。 */
  @Test
  @DisplayName("TC-R25 满血规则按当前部门和下级校验员工共现")
  void R25_DepartmentRuleFollowsTheEmployeeAndGuardsReferencedNodes() {
    ConstraintRule rule = new ConstraintRule(2L, "操作共现", ConstraintRule.Relation.USER_ROLE,
        "COREQUISITE", List.of(2L), List.of(3L), null, null, Scope.DEPARTMENT, List.of(20L, 30L, 40L));
    StandardConstraintTypes.Corequisite type = new StandardConstraintTypes.Corequisite();
    Map<Long, Long> parents = Map.of(10L, 0L, 20L, 10L, 30L, 20L, 40L, 10L, 50L, 30L);
    Map<Long, Set<Long>> assigned = Map.of(7L, Set.of(2L));
    ConstraintMemberships outside = new ConstraintMemberships(
        assigned, Map.of(), Map.of(), Map.of(7L, 10L), parents);
    assertThatCode(() -> rule.requireSatisfiedBy(outside, type)).doesNotThrowAnyException();
    for (Long destination : List.of(20L, 30L, 40L, 50L)) {
      ConstraintMemberships moved = new ConstraintMemberships(
          assigned, Map.of(), Map.of(), Map.of(7L, destination), parents);
      assertThatThrownBy(() -> rule.requireSatisfiedBy(moved, type))
          .isInstanceOf(ConstraintRule.Conflict.class);
    }
    ConstraintMemberships missing = new ConstraintMemberships(
        Map.of(), Map.of(), Map.of(), Map.of(), Map.of(20L, 0L));
    assertThatThrownBy(() -> rule.requireSatisfiedBy(missing, type))
        .isInstanceOfSatisfying(DomainRuleViolation.class, error ->
            assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.CONSTRAINT_SCOPE_IN_USE));
  }
}
