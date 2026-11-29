package com.municipal.rbaccore.r07;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.support.DddScope;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对管理子树及总览统计范围。 */
class R07TrustedRootBoundaryTest {
  /** 领域仓储没有可信根时必须拒绝，不能将任意parent为空的部门认成共同根。 */
  @Test
  @DisplayName("TC-R07 来源仓储缺少可信根时拒绝组织范围")
  void R07_missingTrustedRootFailsClosed() {
    OrganizationRepository repository = mock(OrganizationRepository.class);
    when(repository.load()).thenReturn(new OrganizationFacts(null, List.of()));
    assertEquals(
        "MANAGEMENT_SCOPE_DENIED",
        assertThrows(BusinessException.class, () -> new DddScope(repository).facts()).getCode());
  }
}
