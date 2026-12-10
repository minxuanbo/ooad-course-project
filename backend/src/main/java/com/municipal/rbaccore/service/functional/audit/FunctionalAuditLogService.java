package com.municipal.rbaccore.service.functional.audit;

import com.municipal.rbaccore.service.port.audit.AuditLogUseCase;
import com.municipal.rbaccore.service.port.audit.AuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.LogPageResult;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 审计查询外壳执行当前实际门禁，并按公共日志端口读取游标。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalAuditLogService implements AuditLogUseCase {
  private final FunctionalAuthenticationService auth;
  private final FunctionalDepartmentScopeService scope;
  private final AuditQueryGateway queries;

  /** 每批核对可信根；快照细节由公共查询适配器提供。 */
  @Override
  public LogPageResult list(String header, LogQuery query) {
    CurrentIdentity actor = auth.require(header);
    if (!scope.isGlobal(actor)) throw BusinessException.scopeDenied();
    return queries.list(query);
  }
}
