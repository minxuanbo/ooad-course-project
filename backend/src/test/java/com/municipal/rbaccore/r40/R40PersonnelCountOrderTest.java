package com.municipal.rbaccore.r40;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.ddd.JpaUserRepositoryAdapter;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.fullpower.FullPowerJpaUserRepositoryAdapter;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.SearchCriteria;
import com.municipal.rbaccore.service.functional.user.FunctionalUserQueryService;
import com.municipal.rbaccore.service.port.user.UserQuery;
import com.municipal.rbaccore.service.structured.user.StructuredUserQueryService;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import jakarta.persistence.criteria.*;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;

/** 逐个检查人员目录传给仓储的分页谓词，聚合计数不能附加管理员置顶排序。 */
class R40PersonnelCountOrderTest extends FunctionalOrganizationFixture {
  /** 计数的装箱类型和基本类型均不得排序，普通内容查询仍按人员编号排序。 */
  @Test
  @DisplayName("TC-R40 四策略人员查询只给内容页排序")
  void R40_countsOmitPersonnelOrdering() {
    UserQuery query = new UserQuery();
    query.setSize(10);
    doAnswer(
            invocation -> {
              assertContentOrderOnly(invocation.getArgument(0));
              return Page.empty();
            })
        .when(users)
        .searchPersonnel(any(), isNull(), isNull(), any());

    Fixture f = new Fixture();
    when(f.scope.directoryIds(null)).thenReturn(List.of(1L, 2L));
    new StructuredUserQueryService(
            f.auth, f.scope, users, sources, f.permissions, f.departmentService, f.authority)
        .list(HEADER, query);
    new FunctionalUserQueryService(
            auth, scope, users, sources, permissions, organization, authority)
        .list(HEADER, query);
    new JpaUserRepositoryAdapter(users, roles, departments, sources)
        .search(
            new SearchCriteria.Users(
                new OrganizationFacts.Scope(Set.of(1L, 2L)), null, null, null, 0, 10));
    new FullPowerJpaUserRepositoryAdapter(users, roles, departments, sources)
        .search(
            new com.municipal.rbaccore.service.fullpower.domain.model.SearchCriteria.Users(
                new com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts.Scope(
                    Set.of(1L, 2L)),
                null,
                null,
                null,
                0,
                10));
    verify(users, times(4)).searchPersonnel(any(), isNull(), isNull(), any());
  }

  /** 直接运行仓储收到的谓词，排除计数查询生成排序表达式。 */
  @SuppressWarnings("unchecked")
  private void assertContentOrderOnly(Specification<UserEntity> filter) {
    Root<UserEntity> root = mock(Root.class, RETURNS_DEEP_STUBS);
    CriteriaBuilder builder = mock(CriteriaBuilder.class);
    CriteriaQuery<?> query = mock(CriteriaQuery.class);
    for (Class<?> result : List.of(long.class, Long.class)) {
      doReturn(result).when(query).getResultType();
      filter.toPredicate(root, query, builder);
      verify(builder, never()).asc(any());
    }
    doReturn(UserEntity.class).when(query).getResultType();
    Order byId = mock(Order.class);
    when(builder.asc(root.get("id"))).thenReturn(byId);
    filter.toPredicate(root, query, builder);
    verify(query).orderBy(byId);
  }
}
