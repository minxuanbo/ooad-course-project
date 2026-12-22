package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

/** 验证函数式工程的空搜索词的越末页保留总数且不执行内容查询。 */
class R12FunctionalEmptyPageTest {
  /** 空搜索词的越末页保留总数且不执行内容查询。 */
  @Test
  @DisplayName("TC-R12 空搜索词的越末页保留总数且不执行内容查询")
  void R12_emptyPage() {
    UserJpaRepository rows = mock(UserJpaRepository.class, CALLS_REAL_METHODS);
    Specification<UserEntity> scope = (root, query, builder) -> builder.conjunction();
    when(rows.count(scope)).thenReturn(2L);
    PageRequest page = PageRequest.of(1, 2);
    assertEquals(2L, rows.searchPersonnel(scope, null, null, page).getTotalElements());
    assertTrue(rows.searchPersonnel(scope, "", null, page).isEmpty());
    verify(rows, never()).findAll(scope, page);
  }
}
