package com.municipal.rbaccore.service.structured.audit;

import com.municipal.rbaccore.service.port.audit.AuditLogUseCase;
import com.municipal.rbaccore.service.port.audit.AuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.LogEntryResult;
import com.municipal.rbaccore.service.port.audit.LogPageResult;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 结构化日志查询保留实际操作门禁与可信根检查。 */
@Service
@RequiredArgsConstructor
@Transactional
public class StructuredAuditLogService implements AuditLogUseCase {
  private final StructuredAuthenticationService auth;
  private final StructuredDepartmentScopeService scope;
  private final AuditQueryGateway queries;

  /** 每批核对可信根；快照细节由公共查询适配器提供。 */
  @Override
  public LogPageResult list(String header, LogQuery query) {
    requireGlobal(header);
    return queries.list(query);
  }

  /** 详情请求保留页查询的身份与可信根检查。 */
  @Override
  public LogEntryResult detail(String header, long id) {
    requireGlobal(header);
    return queries.detail(id);
  }

  /** 可信根检查对分页及按 ID 读取使用同一规则。 */
  private void requireGlobal(String header) {
    CurrentIdentity actor = auth.require(header);
    if (!scope.isGlobal(actor)) {
      throw BusinessException.scopeDenied();
    }
  }
}
