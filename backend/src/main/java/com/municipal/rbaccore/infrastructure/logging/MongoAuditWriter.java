package com.municipal.rbaccore.infrastructure.logging;

import com.mongodb.MongoException;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriteFailure;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** 审计写入在原调用点独立提交，写入失败只发出脱敏的运维信号。 */
@Service
@RequiredArgsConstructor
public class MongoAuditWriter implements AuditWriter {
  private final MongoAuditStore store;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  /** 存储故障不能改变已经判定的授权结果或业务事务结果。 */
  @Override
  public void record(AuditEvent event) {
    try {
      store.append(event, clock.instant());
    } catch (DataAccessException | MongoException exception) {
      events.publishEvent(new AuditWriteFailure(exception.getClass().getSimpleName()));
    }
  }
}
