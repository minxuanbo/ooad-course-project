package com.municipal.rbaccore.r29;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.client.MongoClient;
import com.municipal.rbaccore.infrastructure.logging.AuthorizationLogDocument;
import com.municipal.rbaccore.infrastructure.logging.MongoAuditStore;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/** 核对未完整恢复的审计元数据不能作为新库初始化。 */
class R29AuditStoreRecoveryTest {
  /** 有旧事件且无有效计数时报告故障，保留现有事件并拒绝复用编号。 */
  @Test
  @DisplayName("TC-R29 旧审计事件缺失提交序号时拒绝返回空快照")
  void R29_RejectsPartialRestore() {
    MongoTemplate mongo = mock(MongoTemplate.class);
    when(mongo.indexOps(AuthorizationLogDocument.class)).thenReturn(mock(IndexOperations.class));
    AuthorizationLogDocument latest = mock(AuthorizationLogDocument.class);
    when(latest.getId()).thenReturn(9L);
    when(mongo.findOne(any(Query.class), eq(AuthorizationLogDocument.class))).thenReturn(latest);
    MongoAuditStore store = new MongoAuditStore(mongo, mock(MongoClient.class));
    when(mongo.findById("authorization_logs", Document.class, "audit_sequences"))
        .thenReturn(null, new Document("lastId", 8L));

    assertThrows(DataRetrievalFailureException.class, store::snapshot);
    assertThrows(DataRetrievalFailureException.class, store::snapshot);
    verify(mongo, never()).upsert(any(Query.class), any(Update.class), eq("audit_sequences"));
  }
}
