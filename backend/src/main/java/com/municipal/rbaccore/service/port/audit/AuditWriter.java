package com.municipal.rbaccore.service.port.audit;

/** 过滤器与管理切面共用的审计写入端口。 */
public interface AuditWriter {

  /** 原调用点独立提交已完成的判定或业务结果。写入失败只发布脱敏运维信号。 */
  void record(AuditEvent event);
}
