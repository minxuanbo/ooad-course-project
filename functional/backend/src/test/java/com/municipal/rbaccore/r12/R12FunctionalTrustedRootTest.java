package com.municipal.rbaccore.r12;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.OrganizationHierarchy;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 函数式层级决策区分可信总部与同类型的其他节点。 */
class R12FunctionalTrustedRootTest {
  /** 同为总部类型的节点仍要区分来源。 */
  @Test
  @DisplayName("TC-R12 只有可信总部能新增分公司")
  void R12_requiresTrustedHeadquarters() {
    assertThat(
            OrganizationHierarchy.allows(
                DepartmentType.HEADQUARTERS, DepartmentType.COMPANY, false))
        .isFalse();
    assertThat(
            OrganizationHierarchy.allows(DepartmentType.HEADQUARTERS, DepartmentType.COMPANY, true))
        .isTrue();
  }
}
