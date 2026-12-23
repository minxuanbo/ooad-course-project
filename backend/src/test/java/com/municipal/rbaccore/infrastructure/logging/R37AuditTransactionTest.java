package com.municipal.rbaccore.infrastructure.logging;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mongodb.MongoException;
import com.mongodb.client.*;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import java.time.Instant;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/** 审计追加失败只交给驱动处理其认可的原始错误。 */
class R37AuditTransactionTest {
  /** 驱动异常保持可重试标签，序号缺失或类型错误禁止写入。 */
  @Test
  @DisplayName("TC-R37 驱动异常保持可重试标签，序号缺失或类型错误禁止写入")
  void R37_appendFailure() throws Exception {
    MongoTemplate template = mock(MongoTemplate.class);
    MongoClient client = mock(MongoClient.class);
    MongoAuditStore audit = new MongoAuditStore(template, client);
    when(template.indexOps(AuthorizationLogDocument.class)).thenReturn(mock(IndexOperations.class));
    when(template.findById("authorization_logs", Document.class, "audit_sequences"))
        .thenReturn(new Document("lastId", 0L));
    ClientSession session = mock(ClientSession.class);
    when(client.startSession()).thenReturn(session);
    when(session.withTransaction(any(), any()))
        .thenAnswer(call -> call.<TransactionBody<?>>getArgument(0).execute());
    MongoTemplate operations = mock(MongoTemplate.class);
    when(template.withSession(session)).thenReturn(operations);
    MongoException driver = new MongoException("提交失败");
    when(operations.findAndModify(
            any(Query.class),
            any(Update.class),
            any(FindAndModifyOptions.class),
            eq(Document.class),
            eq("audit_sequences")))
        .thenReturn(null, new Document("lastId", "错误"))
        .thenThrow(new DataRetrievalFailureException("写入失败", driver));
    AuditEvent event = mock(AuditEvent.class);
    for (int attempt = 0; attempt < 2; attempt++) {
      assertThrows(DataRetrievalFailureException.class, () -> audit.append(event, Instant.EPOCH));
    }
    assertSame(
        driver, assertThrows(MongoException.class, () -> audit.append(event, Instant.EPOCH)));
    verify(operations, never()).insert(any(AuthorizationLogDocument.class));
    verify(session, times(3)).close();
  }
}
