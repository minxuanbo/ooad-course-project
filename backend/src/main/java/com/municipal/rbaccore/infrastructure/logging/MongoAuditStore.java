package com.municipal.rbaccore.infrastructure.logging;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.mongodb.MongoException;
import com.mongodb.ReadConcern;
import com.mongodb.TransactionOptions;
import com.mongodb.WriteConcern;
import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoClient;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** 使用只属于审计库的提交序号保持跨线程、跨实例的快照边界。 */
@Component
@RequiredArgsConstructor
public class MongoAuditStore {
  private static final String SEQUENCES = "audit_sequences";
  private static final String AUDIT_SEQUENCE = "authorization_logs";
  private static final String LAST_ID = "lastId";
  private static final TransactionOptions APPEND_OPTIONS =
      TransactionOptions.builder()
          .readConcern(ReadConcern.SNAPSHOT)
          .writeConcern(WriteConcern.MAJORITY)
          .build();

  private final MongoTemplate mongo;
  private final MongoClient client;
  private volatile boolean initialized;

  /** 序号与事件在同一 MongoDB 事务提交，后分配的序号不会先于旧序号可见。 */
  public void append(AuditEvent event, Instant occurredAt) {
    initialize();
    try (ClientSession session = client.startSession()) {
      session.withTransaction(() -> {
        MongoOperations operations = mongo.withSession(session);
        try {
          Document counter =
              operations.findAndModify(
                  query(where("_id").is(AUDIT_SEQUENCE)),
                  new Update().inc(LAST_ID, 1L),
                  FindAndModifyOptions.options().returnNew(true),
                  Document.class,
                  SEQUENCES);
          operations.insert(new AuthorizationLogDocument(sequence(counter), event, occurredAt));
          return null;
        } catch (DataAccessException exception) {
          // 保留驱动的事务标签以重试有明确回滚结论的写冲突。
          if (exception.getCause() instanceof MongoException mongoFailure) {
            throw mongoFailure;
          }
          throw exception;
        }
      }, APPEND_OPTIONS);
    }
  }

  /** 读取最近提交的序号，分页时即使查不到匹配记录也保留该上界。 */
  public long snapshot() {
    return sequence(ready().findById(AUDIT_SEQUENCE, Document.class, SEQUENCES));
  }

  /** Mongo 不可用时允许应用启动，以实际请求触发初始化并在恢复后重试。 */
  MongoTemplate ready() {
    initialize();
    return mongo;
  }

  /** 所有进程使用相同的初始化数据和索引，重复调用不清理历史记录。 */
  private void initialize() {
    if (initialized) {
      return;
    }
    IndexOperations indexes = mongo.indexOps(AuthorizationLogDocument.class);
    for (String field : List.of("username", "userId", "appCode", "eventType", "allowed", "occurredAt")) {
      indexes.createIndex(new Index().on(field, Direction.ASC).on("id", Direction.DESC));
    }
    indexes.createIndex(new Index().on("requestId", Direction.ASC));
    // 先读取最新事件，再查只增不减的序号，避免把并发正常提交误判成恢复故障。
    Query tail = new Query().with(Sort.by(Direction.DESC, "id"));
    tail.fields().include("id");
    AuthorizationLogDocument latest = mongo.findOne(tail, AuthorizationLogDocument.class);
    Document counter = mongo.findById(AUDIT_SEQUENCE, Document.class, SEQUENCES);
    if (latest != null && (counter == null || sequence(counter) < latest.getId())) {
      throw new DataRetrievalFailureException("现有审计事件缺少对应的提交序号");
    }
    if (counter == null) {
      mongo.upsert(query(where("_id").is(AUDIT_SEQUENCE)), new Update().setOnInsert(LAST_ID, 0L), SEQUENCES);
    } else {
      sequence(counter);
    }
    initialized = true;
  }

  /** 序列丢失时显式报告存储故障，避免返回看似有效的空快照。 */
  private static long sequence(Document counter) {
    if (counter == null || !(counter.get(LAST_ID) instanceof Long lastId)) {
      throw new DataRetrievalFailureException("审计序列不可用");
    }
    return lastId;
  }
}
