package com.municipal.rbaccore.infrastructure.logging;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.audit.AuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.LogEntryResult;
import com.municipal.rbaccore.service.port.audit.LogPageResult;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.mongodb.MongoException;
import com.municipal.rbaccore.service.port.audit.AuditStorageUnavailableException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.function.Supplier;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/** 从 MongoDB 查询日志并投影脱敏字段，应用目录继续从 MySQL 读取。 */
@Component
@RequiredArgsConstructor
public class MongoAuditQueryGateway implements AuditQueryGateway {
  private final MongoAuditStore store;
  private final AuditPageCursor cursors;
  private final ObjectMapper mapper;
  private final ApplicationSystemJpaRepository systems;

  /** 同快照total不随翻页缩小，查询产生的新技术记录不进入旧快照。 */
  @Override
  public LogPageResult list(LogQuery query) {
    String fingerprint = fingerprint(query);
    AuditPageCursor.Position position = mongoRead(() -> {
      long maximum = store.snapshot();
      return query.getCursor() == null
          ? new AuditPageCursor.Position(maximum, Long.MAX_VALUE)
          : cursors.decode(query.getCursor(), fingerprint, maximum);
    });
    long total = mongoRead(() -> store.ready().count(
        filter(query, position.snapshot(), null), AuthorizationLogDocument.class));
    List<AuthorizationLogDocument> page = mongoRead(() -> store.ready().find(
        filter(query, position.snapshot(), position.before())
            .with(Sort.by(Sort.Direction.DESC, "id"))
            .limit(query.getLimit() + 1),
        AuthorizationLogDocument.class));
    boolean more = page.size() > query.getLimit();
    List<AuthorizationLogDocument> selected =
        page.subList(0, Math.min(query.getLimit(), page.size()));
    List<LogEntryResult> items = selected.stream().map(MongoAuditQueryGateway::toResult).toList();
    String next =
        more ? cursors.encode(position.snapshot(), selected.getLast().getId(), fingerprint) : null;
    List<SystemResult> catalog =
        systems.findAll(Sort.by("id")).stream()
            .map(
                system -> {
                  SystemResult result = CloneFactory.copy(new SystemResult(), system);
                  result.setEnabled(system.isEnabled());
                  return result;
                })
            .toList();
    return new LogPageResult(items, next, more, position.snapshot(), total, catalog);
  }

  /** 详情和列表使用同一字段白名单。 */
  @Override
  public LogEntryResult detail(long id) {
    AuthorizationLogDocument log =
        mongoRead(() -> store.ready().findById(id, AuthorizationLogDocument.class));
    if (log == null) {
      throw new BusinessException(404, "AUDIT_LOG_NOT_FOUND", "审计日志不存在");
    }
    return toResult(log);
  }

  /** 使用同一组筛选构建快照总数和搜索页，ID 继续上界对当前页独占。 */
  private Query filter(LogQuery query, long snapshot, Long before) {
    Criteria id = Criteria.where("id").lte(snapshot);
    if (before != null) {
      id.lt(before);
    }
    Query result = Query.query(id);
    if (query.getUserId() != null) {
      result.addCriteria(Criteria.where("userId").is(query.getUserId()));
    }
    if (query.getUsername() != null) {
      result.addCriteria(Criteria.where("username").is(query.getUsername()));
    }
    if (query.getAppCode() != null) {
      result.addCriteria(Criteria.where("appCode").is(query.getAppCode()));
    }
    if (query.getAllowed() != null) {
      result.addCriteria(Criteria.where("allowed").is(query.getAllowed()));
    }
    if (query.getEvent() != null) {
      result.addCriteria(Criteria.where("eventType").is(query.getEvent()));
    }
    if (query.getFrom() != null || query.getTo() != null) {
      Criteria time = Criteria.where("occurredAt");
      if (query.getFrom() != null) {
        time.gte(millisecondCeiling(query.getFrom()));
      }
      if (query.getTo() != null) {
        time.lt(millisecondCeiling(query.getTo()));
      }
      result.addCriteria(time);
    }
    return result;
  }

  /** BSON 时间按毫秒储存，向上取整可准确处理更细粒度的半开边界。 */
  private static Instant millisecondCeiling(Instant instant) {
    Instant truncated = instant.truncatedTo(ChronoUnit.MILLIS);
    return truncated.equals(instant) ? instant : truncated.plusMillis(1);
  }

  /** Mongo 故障转换为审计专用错误，MySQL 目录读取仍走已有错误边界。 */
  private static <T> T mongoRead(Supplier<T> query) {
    try {
      return query.get();
    } catch (DataAccessException | MongoException exception) {
      throw new AuditStorageUnavailableException();
    }
  }

  /** 只复制查询允许出库的字段，未采集的 permissionCode 继续为空。 */
  private static LogEntryResult toResult(AuthorizationLogDocument log) {
    return CloneFactory.copy(new LogEntryResult(), log);
  }

  /** JSON仅用于固定筛选序列的摘要，不承担对象字段映射。 */
  private String fingerprint(LogQuery query) {
    try {
      byte[] serialized =
          mapper.writeValueAsBytes(
              Arrays.asList(
                  query.getUserId(),
                  query.getUsername(),
                  query.getAppCode(),
                  query.getAllowed(),
                  query.getFrom(),
                  query.getTo(),
                  query.getEvent(),
                  query.getLimit()));
      return Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(MessageDigest.getInstance("SHA-256").digest(serialized));
    } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
      throw new BusinessException(500, "INTERNAL_ERROR", "服务器内部错误");
    }
  }
}
