package com.municipal.rbaccore.infrastructure.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.service.port.audit.AuditStorageUnavailableException;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import java.time.Instant;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/** 验证审计查询的 BSON 存储精度和存储故障响应。 */
class R34LogTimeTest {
  /** 同一毫秒内的上界需向上取整，避免漏掉该毫秒的记录。 */
  @Test
  @DisplayName("TC-R34 保留整毫秒下界并向上取整纳秒上界")
  void R34_interval() {
    assertTimeFilter(
        Instant.EPOCH,
        Instant.EPOCH.plusNanos(1),
        new Document("$gte", Instant.EPOCH).append("$lt", Instant.ofEpochMilli(1)));
  }

  /** 只有起始时间时，计数和列表均不应额外限制截止时间。 */
  @Test
  @DisplayName("TC-R34 仅给出起始时间时包含此后全部记录")
  void R34_fromOnly() {
    assertTimeFilter(
        Instant.EPOCH.plusNanos(1), null, new Document("$gte", Instant.ofEpochMilli(1)));
  }

  /** 从公开查询入口核对两次交给 MongoDB 的时间条件。 */
  private void assertTimeFilter(Instant from, Instant to, Document expected) {
    MongoAuditStore store = mock(MongoAuditStore.class);
    MongoTemplate mongo = mock(MongoTemplate.class);
    when(store.ready()).thenReturn(mongo);
    MongoAuditQueryGateway gateway =
        new MongoAuditQueryGateway(
            store,
            null,
            new ObjectMapper().findAndRegisterModules(),
            mock(ApplicationSystemJpaRepository.class));
    LogQuery query = new LogQuery();
    query.setLimit(10);
    query.setFrom(from);
    query.setTo(to);
    gateway.list(query);

    ArgumentCaptor<Query> filters = ArgumentCaptor.forClass(Query.class);
    verify(mongo).count(filters.capture(), eq(AuthorizationLogDocument.class));
    verify(mongo).find(filters.capture(), eq(AuthorizationLogDocument.class));
    for (Query filter : filters.getAllValues()) {
      assertEquals(expected, filter.getQueryObject().get("occurredAt"));
    }
  }

  /** 存储故障必须与查无记录区分。 */
  @Test
  @DisplayName("TC-R34 审计存储不可用时列表和详情均返回 503 及相同业务错误码")
  void R34_unavailable() {
    MongoAuditStore store = mock(MongoAuditStore.class);
    when(store.ready()).thenThrow(new DataRetrievalFailureException("审计服务异常"));
    MongoAuditQueryGateway gateway =
        new MongoAuditQueryGateway(store, null, new ObjectMapper(), null);
    LogQuery query = new LogQuery();
    query.setLimit(10);

    assertUnavailable(assertThrows(AuditStorageUnavailableException.class, () -> gateway.list(query)));
    assertUnavailable(assertThrows(AuditStorageUnavailableException.class, () -> gateway.detail(1L)));
  }

  /** 详情与分页读取遵守同一故障契约，不暴露存储异常。 */
  private void assertUnavailable(AuditStorageUnavailableException error) {
    assertEquals(503, error.getStatus());
    assertEquals("AUDIT_STORAGE_UNAVAILABLE", error.getCode());
    assertEquals("审计日志暂不可用，请稍后重试", error.getMessage());
  }
}
