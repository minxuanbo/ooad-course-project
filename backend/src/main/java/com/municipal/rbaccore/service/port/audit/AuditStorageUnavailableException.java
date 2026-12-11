package com.municipal.rbaccore.service.port.audit;

import com.municipal.rbaccore.service.port.error.BusinessException;

/** 已通过授权的审计读取遇到存储故障时返回稳定错误。 */
public class AuditStorageUnavailableException extends BusinessException {
  /** 错误内容不暴露 MongoDB 的地址、错误参数或底层异常。 */
  public AuditStorageUnavailableException() {
    super(503, "AUDIT_STORAGE_UNAVAILABLE", "审计日志暂不可用，请稍后重试");
  }
}
