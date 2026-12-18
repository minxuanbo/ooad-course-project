package com.municipal.rbaccore.service.port.auth;

import java.time.Instant;
import java.util.List;

/** 本人工作台仅包含可登录的应用及本人最近成功登录的摘要。 */
public record WorkbenchResult(
    String position, List<Entry> applications, long total, int page, int size,
    List<Visit> recent, Previous previousLogin, boolean historyAvailable) {
  /** 应用地址缺失时保留应用名称，客户端不猜测地址。 */
  public record Entry(String code, String name, String entryUrl) {}

  /** 同一应用只保留最后一次成功登录。 */
  public record Visit(String code, String name, String entryUrl, Instant occurredAt) {}

  /** 上一次管理登录只提供时间和掩码地址。 */
  public record Previous(Instant occurredAt, String maskedIp) {}
}
