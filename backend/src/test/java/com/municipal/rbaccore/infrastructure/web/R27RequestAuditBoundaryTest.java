package com.municipal.rbaccore.infrastructure.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.audit.AuditWriter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

/** 核对审计过滤器对非 API 请求的处理。 */
class R27RequestAuditBoundaryTest {
  /** 非API请求只生成追踪号，不混入鉴权事件统计。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R27 非API请求只生成追踪号，不混入鉴权事件统计。")
  void R27_NonApiRequestsAreNotRecorded() throws Exception {
    AuditWriter recorder = mock(AuditWriter.class);
    MockHttpServletResponse response = new MockHttpServletResponse();
    new RequestAuditFilter(recorder, new ClientIpResolver(""))
        .doFilterInternal(
            new MockHttpServletRequest("GET", "/favicon.ico"),
            response,
            (request, res) -> ((jakarta.servlet.http.HttpServletResponse) res).setStatus(404));
    assertNotNull(response.getHeader("X-Request-Id"));
    verifyNoInteractions(recorder);
  }
}
