package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

/** 核对空结果页的计数与查询次数。 */
class R11FunctionalEmptyPageTest {
  /** 空搜索词的越末页保留总数且不执行内容查询。 */
  @Test
  @DisplayName("TC-R11 空搜索词的越末页保留总数且不执行内容查询")
  void R11_emptyPage() {
    UserJpaRepository rows = mock(UserJpaRepository.class, CALLS_REAL_METHODS);
    Specification<UserEntity> scope = (root, query, builder) -> builder.conjunction();
    when(rows.count(scope)).thenReturn(2L);
    PageRequest page = PageRequest.of(1, 2);
    assertEquals(2L, rows.searchPersonnel(scope, null, null, page).getTotalElements());
    assertTrue(rows.searchPersonnel(scope, "", null, page).isEmpty());
    verify(rows, never()).findAll(scope, page);
  }
}
