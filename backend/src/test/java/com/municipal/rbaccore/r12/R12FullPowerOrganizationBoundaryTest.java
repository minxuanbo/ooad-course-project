package com.municipal.rbaccore.r12;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.DepartmentMaintenance;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.shared.FullPowerOrganizationBoundaryFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证满血模型的部门维护范围和层级约束。 */
class R12FullPowerOrganizationBoundaryTest extends FullPowerOrganizationBoundaryFixture {
  /** 任职部门只可新增下级，角色占用也阻止删除。 */
  @Test
  @DisplayName("TC-R12 拒绝本级改名和上级新增，区分角色占用与空节点")
  void R12_limitsDepartmentChangesToManagedChildren() {
    DepartmentMaintenance authority =
        new DepartmentMaintenance(leader, new OrganizationFacts(1L, List.of(root, own, project)));
    assertThat(assertThrows(DomainRuleViolation.class, () -> own.renameTo("改名", authority)).rule())
        .isEqualTo(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED);
    assertThat(own.name()).isEqualTo("研发部");
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> root.openChild("NEW", "新部门", Department.Type.DEPARTMENT, authority))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED);
    assertThat(authority.canDelete(project, new OrganizationFacts.Usage(false, false))).isTrue();
    assertThat(authority.canDelete(project, new OrganizationFacts.Usage(false, false, true)))
        .isFalse();
  }

  /** 受损目录中双向遍历均须终止，脱离可信根的节点不能被当作全局范围。 */
  @Test
  @DisplayName("TC-R12 环、断开的子树和未受信的总部都不能提供全局管理范围")
  void R12_limitsScopeWhenSourceTreeIsDamaged() {
    Department cyclic = new Department(2L, "RD", "研发部", 3L, Department.Type.DEPARTMENT, false);
    OrganizationFacts facts = new OrganizationFacts(1L, List.of(cyclic, project, root));
    assertThat(OrganizationPolicy.ancestors(facts, 2L)).containsExactlyInAnyOrder(2L, 3L);
    assertThat(OrganizationPolicy.scope(facts, 3L).departmentIds())
        .containsExactlyInAnyOrder(2L, 3L);
    assertThat(OrganizationPolicy.global(facts, 1L)).isFalse();
    assertThat(OrganizationPolicy.global(new OrganizationFacts(2L, facts.departments()), 2L))
        .isFalse();
    assertThat(OrganizationPolicy.allowsChild(root, Department.Type.COMPANY, 2L)).isFalse();
    assertThat(OrganizationPolicy.allowsChild(root, Department.Type.HEADQUARTERS, 1L)).isFalse();
  }
}
