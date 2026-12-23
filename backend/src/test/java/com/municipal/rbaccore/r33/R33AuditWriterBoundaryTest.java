package com.municipal.rbaccore.r33;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.municipal.rbaccore.infrastructure.logging.MongoAuditStore;
import com.municipal.rbaccore.infrastructure.logging.MongoAuditWriter;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriteFailure;
import java.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataRetrievalFailureException;

/** R33 审计写入故障通知仅传递故障类型。 */
class R33AuditWriterBoundaryTest {
  /** 故障不传播到原业务请求，异常内容也不会随运维信号发送。 */
  @Test
  @DisplayName("TC-R33 写入故障只通知异常类型，不传播敏感内容")
  void R33_PublishesOnlyTheFailureType() {
    MongoAuditStore store = mock(MongoAuditStore.class);
    doThrow(new DataRetrievalFailureException("sensitive detail")).when(store).append(any(), any());
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    MongoAuditWriter writer = new MongoAuditWriter(store, Clock.systemUTC(), events);
    assertDoesNotThrow(() -> writer.record(mock(AuditEvent.class)));
    ArgumentCaptor<AuditWriteFailure> failure = ArgumentCaptor.forClass(AuditWriteFailure.class);
    verify(events).publishEvent(failure.capture());
    assertEquals("DataRetrievalFailureException", failure.getValue().exceptionType());
  }
}
