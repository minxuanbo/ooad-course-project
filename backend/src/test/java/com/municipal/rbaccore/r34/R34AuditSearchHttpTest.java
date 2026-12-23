package com.municipal.rbaccore.r34;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.in;
import static com.mongodb.client.model.Sorts.descending;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.logging.AuditPageCursor;
import com.municipal.rbaccore.infrastructure.logging.MongoAuditQueryGateway;
import com.municipal.rbaccore.infrastructure.logging.MongoAuditStore;
import com.mongodb.client.MongoClient;
import com.mongodb.client.ClientSession;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Updates;
import java.time.Instant;
import java.util.Date;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.LogPageResult;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.nio.charset.StandardCharsets;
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
class R34AuditSearchHttpTest extends ManagementHttpFixture {
  private static final String USER_LIST = "/api/users";

  @Autowired
  private MongoAuditStore auditStore;
  @Autowired
  private MongoClient auditClient;

  private static final String BATCH_FIXTURE = "r26-batch-fixture";
  private static final String EMPTY_FILTER = "?username=r26-no-matching-logs";
  private static final String COMBINED_FILTER_FIXTURE = "r26-combined-filter";
  private static final String OTHER_USERNAME = "r26-other-username";

  /** 列表中的日志可以按ID重新读取，未知记录和未登录请求得到明确响应。 */
  @Test
  @DisplayName("TC-R34 从审计存储重新读取列表中记录的详情")
  void R34_ReadsAuditDetailsById() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    JsonNode page = auditPage("?username=admin&event=LOGIN_SUCCESS", admin);
    JsonNode row = page.path("items").get(0);
    assertNotNull(row);
    String path = LOGS + "/" + row.path("id").asLong();
    ResponseEntity<String> detail = request("GET", path, admin, null);
    assertEquals(200, detail.getStatusCode().value());
    assertEquals(row, body(detail).path("data"));
    assertEquals(401, request("GET", path, null, null).getStatusCode().value());
    ResponseEntity<String> missing = request("GET", LOGS + "/" + Long.MAX_VALUE, admin, null);
    assertEquals(404, missing.getStatusCode().value());
    assertEquals("AUDIT_LOG_NOT_FOUND", body(missing).path("code").asText());
  }

  /** 用超过最大批量的数据检验默认值、合法端点及继续页边界。 */
  @Test
  @DisplayName("TC-R34-A 默认 100 条，支持 limit=1 和 500，最后一页返回一个剩余项")
  void R34_UsesDefaultAndInclusiveBatchLimits() throws Exception {
    String token = token("admin", ADMIN_PASSWORD);
    String filter = "?username=" + BATCH_FIXTURE;
    try {
      for (int i = 0; i < 501; i++) {
        seedAudit("2026-01-01 00:00:00", null, BATCH_FIXTURE, "rbac", true,
            "r26-batch-" + i, "AUTHORIZATION");
      }
      List<Long> descending = auditCollection().find(eq("username", BATCH_FIXTURE))
          .sort(descending("_id")).map(row -> row.getLong("_id")).into(new ArrayList<>());
      assertEquals(501, descending.size());

      JsonNode defaultPage = auditPage(filter, token);
      assertEquals(descending.subList(0, 100), auditIds(defaultPage));
      assertAuditPage(defaultPage, 501, true);
      JsonNode minimum = auditPage(filter + "&limit=1", token);
      assertEquals(descending.subList(0, 1), auditIds(minimum));
      assertAuditPage(minimum, 501, true);

      String maxFilter = filter + "&limit=500";
      JsonNode maximum = auditPage(maxFilter, token);
      assertEquals(descending.subList(0, 500), auditIds(maximum));
      assertAuditPage(maximum, 501, true);
      JsonNode last = auditPage(maxFilter + "&cursor=" + maximum.get("nextCursor").asText(), token);
      assertEquals(descending.subList(500, 501), auditIds(last));
      assertAuditPage(last, 501, false);
      assertEquals(maximum.get("snapshotId"), last.get("snapshotId"));
    } finally {
      auditCollection().deleteMany(eq("username", BATCH_FIXTURE));
    }
  }

  /** 空筛选结果仍带数据库快照上界，且没有可继续翻页的游标。 */
  @Test
  @DisplayName("TC-R34-A 无匹配日志返回零条和快照 ID，继续游标显式为 null")
  void R34_EmptyFilterRetainsSnapshotWithoutCursor() throws Exception {
    String token = token("admin", ADMIN_PASSWORD);
    Long snapshot = auditStore.snapshot();
    assertNotNull(snapshot);
    JsonNode page = auditPage(EMPTY_FILTER, token);
    assertTrue(page.get("items").isArray());
    assertTrue(page.get("items").isEmpty());
    assertEquals(snapshot.longValue(), page.get("snapshotId").asLong());
    assertAuditPage(page, 0, false);
  }

  /** 让固定时间的测试数据经过真实取号与追加事务。 */
  private void seedAudit(String time, Long userId, String username, String app, boolean allowed,
      String requestId, String event) {
    auditStore.append(new AuditEvent(userId, username, event, allowed, requestId,
        allowed ? "OK" : "PERMISSION_DENIED", "GET", USER_LIST, allowed ? 200 : 403, app),
        Instant.parse(time.replace(' ', 'T') + "Z"));
  }

  /** 读取分页需要通过真实 Controller 及契约响应，不直接调用查询适配器。 */
  private JsonNode auditPage(String query, String token) throws Exception {
    ResponseEntity<String> response = request("GET", LOGS + query, token, null);
    assertEquals(200, response.getStatusCode().value());
    return body(response).get("data");
  }

  /** 提取有序主键以与相同筛选条件下的持久化日志对照。 */
  private List<Long> auditIds(JsonNode page) {
    List<Long> ids = new ArrayList<>();
    page.get("items").forEach(item -> ids.add(item.get("id").asLong()));
    return ids;
  }

  /** 检查快照总数、后续页标记及是否提供可继续的游标。 */
  private void assertAuditPage(JsonNode page, long total, boolean hasMore) {
    assertEquals(total, page.get("total").asLong());
    assertEquals(hasMore, page.get("hasMore").asBoolean());
    JsonNode cursor = page.get("nextCursor");
    if (hasMore) {
      assertTrue(cursor.isTextual());
      assertFalse(cursor.asText().isBlank());
    } else {
      assertTrue(cursor.isNull());
    }
  }

  /** 每次改变一个条件，真实查询只保留同时匹配全部条件的持久化行。 */
  @Test
  @DisplayName("TC-R34-B 所有筛选条件同时生效，时间区间含起点且不含终点")
  void R34_CombinesAuditFiltersWithHalfOpenTimeBounds() throws Exception {
    long admin = id("admin");
    String start = "2026-01-01 00:00:00.000";
    List<Object[]> rows = List.of(
        new Object[] {start, admin, COMBINED_FILTER_FIXTURE, "rbac", false, "r26-match", "AUTHORIZATION"},
        new Object[] {start, departmentManagerId, COMBINED_FILTER_FIXTURE, "rbac", false, "r26-user-id", "AUTHORIZATION"},
        new Object[] {start, admin, OTHER_USERNAME, "rbac", false, "r26-username", "AUTHORIZATION"},
        new Object[] {start, admin, COMBINED_FILTER_FIXTURE, "another-app", false, "r26-app", "AUTHORIZATION"},
        new Object[] {start, admin, COMBINED_FILTER_FIXTURE, "rbac", true, "r26-decision", "AUTHORIZATION"},
        new Object[] {start, admin, COMBINED_FILTER_FIXTURE, "rbac", false, "r26-event", "PERMISSION_CHECK"},
        new Object[] {"2025-12-31 23:59:59.999", admin, COMBINED_FILTER_FIXTURE, "rbac", false,
            "r26-before-start", "AUTHORIZATION"},
        new Object[] {"2026-01-01 00:00:01.000", admin, COMBINED_FILTER_FIXTURE, "rbac", false,
            "r26-at-end", "AUTHORIZATION"});
    try {
      for (Object[] row : rows) {
        seedAudit((String) row[0], (Long) row[1], (String) row[2], (String) row[3],
            (Boolean) row[4], (String) row[5], (String) row[6]);
      }
      String query = "?userId=" + admin + "&username=" + COMBINED_FILTER_FIXTURE
          + "&appCode=rbac&allowed=false&event=AUTHORIZATION"
          + "&from=2026-01-01T00:00:00Z&to=2026-01-01T00:00:01Z";
      JsonNode result = auditPage(query, token("admin", ADMIN_PASSWORD));
      assertAuditPage(result, 1, false);
      assertEquals(1, result.path("items").size());
      JsonNode match = result.path("items").get(0);
      assertEquals("r26-match", match.path("requestId").asText());
      assertEquals(admin, match.path("userId").asLong());
      assertFalse(match.path("allowed").asBoolean());
    } finally {
      auditCollection().deleteMany(in("username", COMBINED_FILTER_FIXTURE, OTHER_USERNAME));
    }
  }

  /** 序列化与摘要故障不能产生没有筛选绑定的快照。 */
  @Test
  @DisplayName("TC-R34-D 指纹生成失败时返回内部错误且不生成游标")
  void R34_FingerprintFailuresDoNotReturnUnboundPages() throws Exception {
    ObjectMapper broken = org.mockito.Mockito.mock(ObjectMapper.class);
    org.mockito.Mockito.when(broken.writeValueAsBytes(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("serializer failure") {});
    MongoAuditQueryGateway gateway =
        new MongoAuditQueryGateway(auditStore, new AuditPageCursor(), broken, systems);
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
  @DisplayName("TC-R34 日志快照总数、keyset分页、UTC边界及游标完整性")
  void R34_PaginatesLogsWithStableSnapshot() throws Exception {
    auditCollection().deleteMany(eq("username", "t05-log-fixture"));
    for (int index = 0; index < 5; index++) {
      seedAudit("2026-01-01 00:00:00", null, "t05-log-fixture", "rbac",
          index % 2 == 1, "t05-case", "AUTHORIZATION");
    }
    String token = token("admin", ADMIN_PASSWORD);
    String filter = "?username=t05-log-fixture&limit=2";
    JsonNode first = body(request("GET", LOGS + filter, token, null)).get("data");
    assertEquals(5, first.get("total").asLong());
    assertTrue(first.get("hasMore").asBoolean());
    assertFalse(first.get("items").get(0).has("archivedAt"));
    String cursor = first.get("nextCursor").asText();
    seedAudit("2026-01-01 00:00:00", null, "t05-log-fixture", "rbac", true,
        "t05-new", "AUTHORIZATION");
    Set<Long> seen = new HashSet<>();
    first.get("items").forEach(item -> seen.add(item.get("id").asLong()));
    JsonNode next;
    do {
      next = body(request("GET", LOGS + filter + "&cursor=" + cursor, token, null)).get("data");
      assertEquals(5, next.get("total").asLong());
      assertEquals(first.get("snapshotId"), next.get("snapshotId"));
      next.get("items").forEach(item -> assertTrue(seen.add(item.get("id").asLong())));
      cursor = next.get("nextCursor").isNull() ? null : next.get("nextCursor").asText();
    } while (cursor != null);
    assertEquals(5, seen.size());
    assertFalse(next.get("hasMore").asBoolean());
    String firstCursor = first.get("nextCursor").asText();
    String signed = new String(Base64.getUrlDecoder().decode(firstCursor), StandardCharsets.UTF_8);
    int signatureStart = signed.lastIndexOf(':') + 1;
    char replacement = signed.charAt(signatureStart) == 'A' ? 'B' : 'A';
    String changedSignature =
        signed.substring(0, signatureStart) + replacement + signed.substring(signatureStart + 1);
    String tamperedCursor =
        Base64.getUrlEncoder().withoutPadding()
            .encodeToString(changedSignature.getBytes(StandardCharsets.UTF_8));
    for (String invalid : List.of(
        "?username=t05-log-fixture&limit=3&cursor=" + firstCursor,
        EMPTY_FILTER + "&limit=2&cursor=" + firstCursor,
        filter + "&cursor=" + tamperedCursor)) {
      ResponseEntity<String> response = request("GET", LOGS + invalid, token, null);
      assertEquals(400, response.getStatusCode().value());
      assertEquals("INVALID_CURSOR", body(response).get("code").asText());
    }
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
  @DisplayName("TC-R34 低ID日志延迟提交时同一快照的记录集合与总数保持稳定")
  void R34_ConcurrentAuditCommitsPreserveSnapshotMembership() throws Exception {
    String username = "r14-concurrent-snapshot";
    auditCollection().deleteMany(eq("username", username));
    auditWriter.record(snapshotEvent(username, "r14-seed-one"));
    auditWriter.record(snapshotEvent(username, "r14-seed-two"));
    ExecutorService workers = Executors.newSingleThreadExecutor();
    try (ClientSession delayed = auditClient.startSession()) {
      delayed.startTransaction();
      Document counter = auditMongo.getCollection("audit_sequences").findOneAndUpdate(
          delayed, eq("_id", "authorization_logs"), Updates.inc("lastId", 1L),
          new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
      auditCollection().insertOne(delayed, new Document("_id", counter.getLong("lastId"))
          .append("username", username).append("request_id", "r14-delayed-commit")
          .append("occurred_at", new Date()));
      CountDownLatch secondStarted = new CountDownLatch(1);
      Future<?> following =
          workers.submit(
              () -> {
                secondStarted.countDown();
                auditWriter.record(snapshotEvent(username, "r14-following-commit"));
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
      delayed.commitTransaction();
      following.get(5, TimeUnit.SECONDS);
      assertNotNull(first.getNextCursor());
      query.setCursor(first.getNextCursor());
      LogPageResult next = auditQueries.list(query);
      assertEquals(first.getSnapshotId(), next.getSnapshotId());
      assertEquals(first.getTotal(), next.getTotal(), "晚提交日志不能进入已经建立的快照");
      assertEquals(2, first.getTotal());
      assertEquals(1, next.getItems().size());
      assertEquals("r14-seed-one", next.getItems().getFirst().getRequestId());
      query.setCursor(null);
      assertEquals(4, auditQueries.list(query).getTotal(), "刷新查询后仍应能看到全部已提交日志");
    } finally {
      workers.shutdownNow();
    }
  }

  /** 日志查询拒绝无效批量、时间区间和筛选枚举。 */
  @Test
  @DisplayName("TC-R34 审计查询拒绝非法 limit、主体及时间范围")
  void R34_RejectsInvalidAuditQueryParameters() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    for (String query :
        List.of(
            "?limit=0",
            "?limit=501",
            "?limit=1.5",
            "?limit=2147483648",
            "?allowed=yes",
            "?userId=0",
            "?from=today",
            "?from=2026-01-01T08:00:00%2B08:00",
            "?from=2026-01-01T00:00:00Z&to=2026-01-01T00:00:00Z",
            "?from=2026-01-01T00:00:01Z&to=2026-01-01T00:00:00Z")) {
      ResponseEntity<String> response = request("GET", LOGS + query, admin, null);
      assertEquals(400, response.getStatusCode().value(), query);
      JsonNode result = body(response);
      assertEquals("INVALID_ARGUMENT", result.get("code").asText(), query);
      assertTrue(result.get("data").isNull(), query);
    }
    assertEquals(405, request("POST", LOGS + "/archive", admin, Map.of()).getStatusCode().value());
  }
}
