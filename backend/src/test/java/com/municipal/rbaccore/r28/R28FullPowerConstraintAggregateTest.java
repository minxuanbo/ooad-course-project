package com.municipal.rbaccore.r28;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintMemberships;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.StandardConstraintTypes;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** RBAC2 规则本身根据配置闭包表达冲突。 */
class R28FullPowerConstraintAggregateTest {

  /** 停用口径独立的配置边仍导致冲突，断开后可重新验证。 */
  @Test
  @DisplayName("TC-R28 满血规则根据父链向实际主体报告冲突")
  void R28_RuleRejectsInheritedMembershipAndAcceptsRetry() {
    ConstraintRule rule = new ConstraintRule(1L, "继承互斥", ConstraintRule.Relation.USER_ROLE,
        "MUTEX", List.of(2L, 3L), List.of(), null, null);
    StandardConstraintTypes.Mutex mutex = new StandardConstraintTypes.Mutex();
    Map<Long, Set<Long>> assigned = Map.of(7L, Set.of(2L));
    ConstraintMemberships conflict = new ConstraintMemberships(assigned, Map.of(), Map.of(2L, Set.of(3L)));
    assertThatThrownBy(() -> rule.requireSatisfiedBy(conflict, mutex))
        .isInstanceOfSatisfying(DomainRuleViolation.class, error -> {
          assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.RBAC_CONSTRAINT_VIOLATION);
          assertThat(error).hasMessageContaining("员工 #7");
        });
    ConstraintMemberships resolved = new ConstraintMemberships(assigned, Map.of(), Map.of());
    assertThatCode(() -> rule.requireSatisfiedBy(resolved, mutex)).doesNotThrowAnyException();
  }
}
