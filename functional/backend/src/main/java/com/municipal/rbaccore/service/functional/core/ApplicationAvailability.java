package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.resource.ConnectionStatus;

/** 已确认目标为外部应用后，合并启停意图和旧接入状态。 */
public enum ApplicationAvailability {
  KEEP,
  ENABLE,
  DISABLE,
  CONFLICT;

  /** 两种输入含义相反时拒绝，均未指定时保留原状。 */
  public static ApplicationAvailability decide(Boolean enabled, ConnectionStatus status) {
    if (status == null && enabled == null) {
      return KEEP;
    }
    boolean connected = status == ConnectionStatus.CONNECTED;
    if (enabled != null && status != null && enabled != connected) {
      return CONFLICT;
    }
    return (status == null ? Boolean.TRUE.equals(enabled) : connected) ? ENABLE : DISABLE;
  }
}
