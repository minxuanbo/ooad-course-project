package com.municipal.rbaccore.r06;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.fullpower.FullPowerJpaUserRepositoryAdapter;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 人员查询及统计在空部门范围内不读取全组织数据。 */
class R06FullPowerEmptyPersonnelScopeTest extends FunctionalOrganizationFixture {
  /** 空部门集合不应退化为全公司查询，空页保留请求窗口。 */
  @Test
  @DisplayName("TC-R06 FullPower 空范围人员页及人数统计都为空")
  void R06_emptyScopeReturnsNoPersonnel() {
    FullPowerJpaUserRepositoryAdapter repository =
        new FullPowerJpaUserRepositoryAdapter(users, roles, departments, sources);
    com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts.Scope empty =
        new com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts.Scope(Set.of());
    assertEquals(
        new com.municipal.rbaccore.service.fullpower.domain.model.DomainPage<>(3, 10, 0, List.of()),
        repository.search(
            new com.municipal.rbaccore.service.fullpower.domain.model.SearchCriteria.Users(
                empty, null, null, null, 3, 10)));
    assertEquals(
        new com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts.Statistics(
            0, 0, List.of()),
        repository.statistics(empty));
    verifyNoInteractions(users);
  }
}
