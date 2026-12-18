package com.municipal.rbaccore.api.auth.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult;
import java.time.Instant;
import java.util.List;

/** 工作台响应与管理目录、全局审计详情相互独立。 */
public record WorkbenchVO(
    String position, List<EntryVO> applications, long total, int page, int size,
    List<VisitVO> recent, PreviousVO previousLogin, boolean historyAvailable) {
  /** 仅暴露用于打开应用的公开入口。 */
  @CopyFrom(WorkbenchResult.Entry.class)
  public record EntryVO(String code, String name, String entryUrl) {}

  /** 最近使用的应用保留独立入口，不依赖当前页。 */
  @CopyFrom(WorkbenchResult.Visit.class)
  public record VisitVO(String code, String name, String entryUrl, Instant occurredAt) {}

  /** 本人上次登录信息。 */
  @CopyFrom(WorkbenchResult.Previous.class)
  public record PreviousVO(Instant occurredAt, String maskedIp) {}
}
