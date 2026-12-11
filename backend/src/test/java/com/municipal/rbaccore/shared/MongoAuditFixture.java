package com.municipal.rbaccore.shared;

import static com.mongodb.client.model.Filters.eq;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mongodb.client.MongoCollection;
import java.util.ArrayList;
import java.util.List;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

/** 直接查询隔离 MongoDB，验证 HTTP 事件确实持久化。 */
public abstract class MongoAuditFixture {
  @Autowired
  protected MongoTemplate auditMongo;

  /** 原生集合读取绕开应用查询适配器。 */
  protected MongoCollection<Document> auditCollection() {
    return auditMongo.getCollection("authorization_logs");
  }

  /** 根据响应请求标识检查事件数和字段。 */
  protected List<Document> auditForRequest(String requestId) {
    return auditCollection().find(eq("request_id", requestId)).into(new ArrayList<>());
  }

  /** 对预期只产生一条审计的请求检查去重。 */
  protected Document auditOne(String requestId) {
    List<Document> events = auditForRequest(requestId);
    assertEquals(1, events.size());
    return events.getFirst();
  }

  /** 按独立的 BSON 条件核对持久化结果。 */
  protected long auditCount(Bson filter) {
    return auditCollection().countDocuments(filter);
  }
}
