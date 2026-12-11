package com.municipal.rbaccore.service.port.audit;

/** 审计写故障信号只含异常类型，避免携带身份、命令及原始错误内容。 */
public record AuditWriteFailure(String exceptionType) {}
