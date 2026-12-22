package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.repository.RoleDepartmentPredicates;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的未指定目标部门时只使用历史归属且空范围不放行。 */
class R15FunctionalMissingDepartmentTest {
  /** 未指定目标部门时只使用历史归属且空范围不放行。 */
  @Test
  @DisplayName("TC-R15 未指定目标部门时只使用历史归属且空范围不放行")
  void R15_missingDepartment() {
    CriteriaBuilder query = mock(CriteriaBuilder.class);
    Predicate denied = mock(Predicate.class);
    when(query.disjunction()).thenReturn(denied);
    assertSame(denied, RoleDepartmentPredicates.allowed(null, null, query, null, Set.of()));
  }
}
