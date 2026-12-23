package com.municipal.rbaccore.r09;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.support.DddScope;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对组织目录的可信根边界。 */
class R09TrustedRootBoundaryTest {
  /** 领域仓储没有可信根时必须拒绝，不能将任意parent为空的部门认成共同根。 */
  @Test
  @DisplayName("TC-R09 来源仓储缺少可信根时拒绝组织范围")
  void R09_missingTrustedRootFailsClosed() {
    OrganizationRepository repository = mock(OrganizationRepository.class);
    when(repository.load()).thenReturn(new OrganizationFacts(null, List.of()));
    assertEquals(
        "MANAGEMENT_SCOPE_DENIED",
        assertThrows(BusinessException.class, () -> new DddScope(repository).facts()).getCode());
  }
}
