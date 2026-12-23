package com.municipal.rbaccore.infrastructure.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.audit.AuditWriter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

/** 核对审计过滤器对非 API 请求的处理。 */
class R33RequestAuditBoundaryTest {
  private static final String VIEW_PERMISSION = "/auth/api-permissions/CV";

  /** 最终拒绝优先于先前的权限判定，不得把拒绝记录成 OK。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R33 权限校验通过后请求被拒绝仍应记为失败")
  void R33_finalRejectionOverridesCheck() throws Exception {
    AuditWriter writer = mock(AuditWriter.class);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", VIEW_PERMISSION);
    MockHttpServletResponse response = new MockHttpServletResponse();
    new RequestAuditFilter(writer, new ClientIpResolver(""))
        .doFilterInternal(request, response, (req, res) -> {
          req.setAttribute("permissionCheckDecision", true);
          req.setAttribute("errorCode", "PERMISSION_DENIED");
          response.setStatus(403);
        });
    verify(writer).record(argThat(event -> !event.allowed() && "PERMISSION_DENIED".equals(event.reason())));
  }
  /** 非API请求只生成追踪号，不混入鉴权事件统计。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R33 非API请求只生成追踪号，不混入鉴权事件统计。")
  void R33_NonApiRequestsAreNotRecorded() throws Exception {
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
