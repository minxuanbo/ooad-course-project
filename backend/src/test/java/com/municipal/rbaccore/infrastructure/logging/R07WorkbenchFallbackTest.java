package com.municipal.rbaccore.infrastructure.logging;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.service.port.auth.*;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.domain.Page;
import org.springframework.test.util.ReflectionTestUtils;

/** 工作台不依赖全局审计可用性，也不向用户返回完整网络地址。 */
class R07WorkbenchFallbackTest {
  /** 历史服务不可用时保留工作台分页。 */
  @Test
  @DisplayName("TC-R07 历史服务不可用时保留工作台分页")
  void R07_emptyPage() throws Exception {
    ApplicationSystemJpaRepository systems = mock(ApplicationSystemJpaRepository.class);
    ApplicationProfileJpaRepository profiles = mock(ApplicationProfileJpaRepository.class);
    MongoAuditStore store = mock(MongoAuditStore.class);
    when(store.ready()).thenThrow(new DataRetrievalFailureException("未就绪"));
    when(systems.workbenchPage(any(), eq(""), any())).thenReturn(Page.empty());
    WorkbenchResult result =
        new WorkbenchReadAdapter(systems, profiles, store)
            .read(1L, "主管", Set.of(), new WorkbenchQuery(null, 0, 10));
    assertFalse(result.historyAvailable());
    assertNull(result.previousLogin());
    assertTrue(result.applications().isEmpty());
    verifyNoInteractions(profiles);
  }

  /** 缺失异常地址不展示且 IPv6 仅保留首段。 */
  @Test
  @DisplayName("TC-R07 缺失异常地址不展示且 IPv6 仅保留首段")
  void R07_addressMask() throws Exception {
    WorkbenchReadAdapter reader = new WorkbenchReadAdapter(null, null, null);
    for (String address : new String[] {null, " ", "localhost"}) {
      assertNull(ReflectionTestUtils.invokeMethod(reader, "mask", address));
    }
    assertEquals("2001:***", ReflectionTestUtils.invokeMethod(reader, "mask", "2001:db8::9"));
  }
}
