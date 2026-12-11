package com.municipal.rbaccore.infrastructure.logging;

import cn.edu.xmu.clonefactory.CopyTo;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.LogEntryResult;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

/** 持久化白名单中的审计字段，MongoDB 文档不关联业务实体。 */
@Document("authorization_logs")
@CopyTo(LogEntryResult.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuthorizationLogDocument {
  @Id
  private Long id;

  @Field("occurred_at")
  private Instant occurredAt;

  @Field("user_id")
  private Long userId;

  private String username;

  @Field("app_code")
  private String appCode;

  private Boolean allowed;

  @Field("request_id")
  private String requestId;

  private String reason;

  @Field("event_type")
  private String eventType;

  @Field("http_method")
  private String httpMethod;

  @Field("request_path")
  private String requestPath;

  @Field("http_status")
  private int httpStatus;

  @Field("client_ip")
  private String clientIp;

  /** 使用已分配序号及事件时钟，写入前再去除路径上的查询串和片段。 */
  AuthorizationLogDocument(long id, AuditEvent event, Instant occurredAt) {
    this.id = id;
    this.occurredAt = occurredAt;
    userId = event.userId();
    username = event.username();
    appCode = event.appCode();
    allowed = event.allowed();
    requestId = event.requestId();
    reason = event.reason();
    eventType = event.eventType();
    httpMethod = event.httpMethod();
    String path = event.requestPath().split("[?#]", 2)[0];
    requestPath = path.substring(0, Math.min(path.length(), 512));
    httpStatus = event.httpStatus();
    clientIp = event.clientIp();
  }
}
