package com.municipal.rbaccore.r15;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.shared.FullPowerDelegationFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 人员调动失败保留任职，停用后中止有效授权。 */
class R15FullPowerTransferBoundaryTest extends FullPowerDelegationFixture {
  /** 调动及停用依次验证部门保留和角色失效。 */
  @Test
  @DisplayName("TC-R15 拒绝调入已删部门，停用后保留原角色但不提供授权")
  void R15_preservesCurrentAssignmentOnFailedTransfer() {
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> actor.transfer(removed, Set.of(1L), Set.of(1L, 2L)))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED);
    assertThat(actor.department()).isSameAs(root);
    AuthorizationFacts facts = new AuthorizationFacts(actor);
    assertThat(facts.canMaintain(2L, Set.of())).isFalse();
    assertThat(facts.applicableRoles()).containsExactly(base);
    actor.disable();
    assertThat(actor.canAdministerRoles()).isFalse();
    assertThat(facts.applicableRoles()).isEmpty();
    assertThat(actor.roles()).containsExactly(base);
  }
}
