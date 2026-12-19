package com.municipal.rbaccore.r10;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.DepartmentMaintenance;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.shared.DddDelegationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 部门新增和改名按不同可维护范围判断。 */
class R10DddDepartmentScopeTest extends DddDelegationFixture {
  /** 操作者可在自身部门建下级，不能改名本级或在上级建节点。 */
  @Test
  @DisplayName("TC-R10 部门改名和新增子节点分别应用严格下级与管理范围")
  void R10_protectsOwnDepartmentAndAncestors() {
    DepartmentMaintenance authority = new DepartmentMaintenance(actor, organization);
    assertThat(assertThrows(DomainRuleViolation.class, () -> authority.rename(own, "改名")).rule())
        .isEqualTo(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> authority.createChild(root, "NEW", "新部门", Department.Type.DEPARTMENT))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED);
    assertThat(authority.createChild(own, "PROJ", "项目", Department.Type.PROJECT).parentId())
        .isEqualTo(own.id());
  }
}
