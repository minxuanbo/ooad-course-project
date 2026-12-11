package com.municipal.rbaccore.api.audit;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.audit.dto.LogQueryDTO;
import com.municipal.rbaccore.api.audit.vo.LogEntryVO;
import com.municipal.rbaccore.api.audit.vo.LogPageVO;
import com.municipal.rbaccore.api.resource.vo.SystemVO;
import com.municipal.rbaccore.service.port.audit.AuditLogUseCase;
import com.municipal.rbaccore.service.port.audit.LogEntryResult;
import com.municipal.rbaccore.service.port.audit.LogPageResult;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.service.port.security.Managed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 最小鉴权日志对获授权的可信根开放分页和详情查询。 */
@RestController
@RequestMapping("/api/authorization-logs")
@Managed
@RequiredArgsConstructor
public class AuditController {
  private final AuditLogUseCase service;

  /** 校验与类型转换在API边界完成，服务负责权限范围和快照一致性。 */
  @GetMapping
  public LogPageVO list(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @Valid
      @ModelAttribute
      LogQueryDTO dto) {
    LogQuery command = CloneFactory.copy(new LogQuery(), dto);
    command.setAllowed(dto.getAllowed() == null ? null : Boolean.valueOf(dto.getAllowed()));
    command.setFrom(LogQueryDTO.parseUtc(dto.getFrom()));
    command.setTo(LogQueryDTO.parseUtc(dto.getTo()));
    LogPageResult result = service.list(header, command);
    LogPageVO view = CloneFactory.copy(new LogPageVO(), result);
    view.setItems(result.getItems().stream().map(AuditController::toView).toList());
    view.setSystems(
        result.getSystems().stream()
            .map(system -> CloneFactory.copy(new SystemVO(), system))
            .toList());
    return view;
  }

  /** 详情按事件 ID 独立读取，复用列表的脱敏投影。 */
  @GetMapping("/{id}")
  public LogEntryVO detail(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      long id) {
    return toView(service.detail(header, id));
  }

  /** 时间以 UTC 文本交给客户端，其他字段由 CloneFactory 从脱敏结果复制。 */
  private static LogEntryVO toView(LogEntryResult item) {
    LogEntryVO view = CloneFactory.copy(new LogEntryVO(), item);
    view.setOccurredAt(item.getOccurredAt().toString());
    return view;
  }
}
