package com.municipal.rbaccore.r29;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.logging.AuditPageCursor;
import com.municipal.rbaccore.infrastructure.logging.JpaAuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.LogPageResult;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对审计筛选、快照及游标。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R29AuditSearchHttpTest extends ManagementHttpFixture {
  /** 真实日志筛选按主体及真假决定，序列化和摘要提供者故障都不能产生无绑定快照。 */
  @Test
  @DisplayName("TC-R29 日志按主体和拒绝结果筛选，指纹生成失败不返回分页数据")
  void R29_AuditFiltersAndFingerprintFailures() throws Exception {
    Long admin = jdbc.queryForObject("SELECT id FROM users WHERE username='admin'", Long.class);
    auditWriter.record(
        new AuditEvent(
            admin,
            "admin",
            "AUTHORIZATION",
            false,
            "r16-boundary",
            "PERMISSION_DENIED",
            "GET",
            USERS,
            403));
    JsonNode result =
        body(request(
                "GET",
                LOGS + "?userId=" + admin + "&allowed=false&username=admin",
                token("admin", ADMIN_PASSWORD),
                null))
            .path("data");
    assertTrue(result.path("total").asLong() > 0);
    for (JsonNode entry : result.path("items")) {
      assertEquals(admin.longValue(), entry.path("userId").asLong());
      assertFalse(entry.path("allowed").asBoolean());
    }
    ObjectMapper broken = org.mockito.Mockito.mock(ObjectMapper.class);
    org.mockito.Mockito.when(broken.writeValueAsBytes(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("serializer failure") {});
    JpaAuditQueryGateway gateway =
        new JpaAuditQueryGateway(auditRows, new AuditPageCursor(), broken, systems);
    assertEquals(
        "INTERNAL_ERROR",
        assertThrows(BusinessException.class, () -> gateway.list(new LogQuery())).getCode());
    try (org.mockito.MockedStatic<java.security.MessageDigest> digest =
        org.mockito.Mockito.mockStatic(
            java.security.MessageDigest.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
      digest
          .when(() -> java.security.MessageDigest.getInstance("SHA-256"))
          .thenThrow(new java.security.NoSuchAlgorithmException("provider unavailable"));
      BusinessException failure =
          assertThrows(BusinessException.class, () -> auditQueries.list(new LogQuery()));
      assertEquals(500, failure.getStatus());
      assertEquals("INTERNAL_ERROR", failure.getCode());
    }
  }

  /** 相同快照翻页不重复、不纳入新记录；伪造和筛选变化均被拒绝。 */
  @Test
  @DisplayName("TC-R29 日志快照总数、keyset分页、UTC边界及游标完整性")
  void R29_PaginatesLogsWithStableSnapshot() throws Exception {
    jdbc.update("DELETE FROM authorization_logs WHERE username='t05-log-fixture'");
    for (int index = 0; index < 5; index++) {
      jdbc.update(
          "INSERT INTO"
              + " authorization_logs(occurred_at,username,app_code,allowed,request_id,reason,event_type,http_method,request_path,http_status)"
              + " VALUES('2026-01-01"
              + " 00:00:00','t05-log-fixture','rbac',?,'t05-case','OK','AUTHORIZATION','GET','/api/users',200)",
          index % 2);
    }
    String token = token("admin", ADMIN_PASSWORD);
    String filter = "?username=t05-log-fixture&limit=2";
    JsonNode first = body(request("GET", LOGS + filter, token, null)).get("data");
    assertEquals(5, first.get("total").asLong());
    assertTrue(first.get("hasMore").asBoolean());
    assertFalse(first.get("items").get(0).has("archivedAt"));
    String cursor = first.get("nextCursor").asText();
    jdbc.update(
        "INSERT INTO"
            + " authorization_logs(occurred_at,username,app_code,allowed,request_id,reason,event_type,http_method,request_path,http_status)"
            + " VALUES('2026-01-01"
            + " 00:00:00','t05-log-fixture','rbac',1,'t05-new','OK','AUTHORIZATION','GET','/api/users',200)");
    Set<Long> seen = new HashSet<>();
    first.get("items").forEach(item -> seen.add(item.get("id").asLong()));
    JsonNode next;
    do {
      next = body(request("GET", LOGS + filter + "&cursor=" + cursor, token, null)).get("data");
      assertEquals(5, next.get("total").asLong());
      next.get("items").forEach(item -> assertTrue(seen.add(item.get("id").asLong())));
      cursor = next.get("nextCursor").isNull() ? null : next.get("nextCursor").asText();
    } while (cursor != null);
    assertEquals(5, seen.size());
    assertFalse(next.get("hasMore").asBoolean());
    assertEquals(
        400,
        request(
                "GET",
                LOGS
                    + "?username=t05-log-fixture&limit=3&cursor="
                    + first.get("nextCursor").asText(),
                token,
                null)
            .getStatusCode()
            .value());
    assertEquals(
        400, request("GET", LOGS + "?cursor=invalid-cursor", token, null).getStatusCode().value());
    assertEquals(
        0,
        body(request(
                "GET", LOGS + "?username=t05-log-fixture&to=2026-01-01T00:00:00Z", token, null))
            .get("data")
            .get("total")
            .asLong());
    assertEquals(
        6,
        body(request(
                "GET",
                LOGS
                    + "?username=t05-log-fixture&from=2026-01-01T00:00:00Z&to=2026-01-01T00:00:01Z",
                token,
                null))
            .get("data")
            .get("total")
            .asLong());
  }

  /** 用真实日志入口暂停较小ID的提交，确保后续追加不能污染已有快照。 */
  @Test
  @DisplayName("TC-R29 低ID日志延迟提交时同一快照的记录集合与总数保持稳定")
  void R29_ConcurrentAuditCommitsPreserveSnapshotMembership() throws Exception {
    String username = "r16-concurrent-snapshot";
    jdbc.update("DELETE FROM authorization_logs WHERE username=?", username);
    auditWriter.record(snapshotEvent(username, "r16-seed-one"));
    auditWriter.record(snapshotEvent(username, "r16-seed-two"));
    Fixtures.AUDIT_GATE.arm();
    ExecutorService workers = Executors.newFixedThreadPool(2);
    try {
      Future<?> delayed =
          workers.submit(() -> auditWriter.record(snapshotEvent(username, "r16-delayed-commit")));
      assertTrue(Fixtures.AUDIT_GATE.stored.await(5, TimeUnit.SECONDS));
      CountDownLatch secondStarted = new CountDownLatch(1);
      Future<?> following =
          workers.submit(
              () -> {
                secondStarted.countDown();
                auditWriter.record(snapshotEvent(username, "r16-following-commit"));
              });
      assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
      try {
        following.get(1, TimeUnit.SECONDS);
      } catch (TimeoutException waitingForEarlierCommit) {
        // 正确实现应等待前一追加事务提交；旧实现会在此之前先提交较大ID。
      }
      LogQuery query = new LogQuery();
      query.setUsername(username);
      query.setLimit(1);
      LogPageResult first = auditQueries.list(query);
      Fixtures.AUDIT_GATE.release.countDown();
      delayed.get(5, TimeUnit.SECONDS);
      following.get(5, TimeUnit.SECONDS);
      assertNotNull(first.getNextCursor());
      query.setCursor(first.getNextCursor());
      LogPageResult next = auditQueries.list(query);
      assertEquals(first.getSnapshotId(), next.getSnapshotId());
      assertEquals(first.getTotal(), next.getTotal(), "晚提交日志不能进入已经建立的快照");
      assertEquals(2, first.getTotal());
      assertEquals(1, next.getItems().size());
      assertEquals("r16-seed-one", next.getItems().getFirst().getRequestId());
      query.setCursor(null);
      assertEquals(4, auditQueries.list(query).getTotal(), "刷新查询后仍应能看到全部已提交日志");
    } finally {
      Fixtures.AUDIT_GATE.release.countDown();
      workers.shutdownNow();
    }
  }

  /** 日志查询拒绝无效批量、时间区间和筛选枚举。 */
  @Test
  @DisplayName("TC-R29 审计查询拒绝非法 limit、主体及时间范围")
  void R29_RejectsInvalidAuditQueryParameters() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    for (String query :
        List.of(
            "?limit=0",
            "?limit=501",
            "?allowed=yes",
            "?userId=0",
            "?from=today",
            "?from=2026-01-01T00:00:00Z&to=2026-01-01T00:00:00Z")) {
      assertEquals(400, request("GET", LOGS + query, admin, null).getStatusCode().value());
    }
    assertEquals(404, request("POST", LOGS + "/archive", admin, Map.of()).getStatusCode().value());
  }
}
