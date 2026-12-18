package com.municipal.rbaccore.service.functional.core;

/** 纯判定只使用校验事实，不接收明文、哈希器或数据库实体。 */
public enum PasswordChange {
  INCORRECT,
  UNCHANGED,
  ACCEPTED;

  /** 原口令校验失败优先，避免对错误凭据暴露其他信息。 */
  public static PasswordChange decide(boolean verified, boolean same) {
    if (!verified) return INCORRECT;
    return same ? UNCHANGED : ACCEPTED;
  }
}
