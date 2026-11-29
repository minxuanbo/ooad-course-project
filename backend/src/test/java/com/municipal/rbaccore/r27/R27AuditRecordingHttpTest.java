package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 核对授权事件的记录与失败隔离。 */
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
class R27AuditRecordingHttpTest extends ManagementHttpFixture {
  /** 真实日志约束故障只产生安全运维事件，不能改写已判定的允许或拒绝。 */
  @Test
  @DisplayName("TC-R27 日志独立事务失败不改变授权结果且不泄漏敏感参数")
  void R27_IsolatesAuditStorageFailure() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    String leader = token("SG000001", PASSWORD);
    int previous = failures.count.get();
    jdbc.execute(
        "CREATE TRIGGER t05_fail_log BEFORE INSERT ON authorization_logs FOR EACH ROW SIGNAL"
            + " SQLSTATE '23000' SET MYSQL_ERRNO=1062,MESSAGE_TEXT='T05 forced log failure'");
    try {
      assertEquals(200, request("GET", USERS, admin, null).getStatusCode().value());
      assertEquals(403, request("GET", LOGS, leader, null).getStatusCode().value());
      assertEquals(401, request("GET", USERS, null, null).getStatusCode().value());
      assertEquals(previous + 3, failures.count.get());
    } finally {
      jdbc.execute("DROP TRIGGER t05_fail_log");
    }
    ResponseEntity<String> restored = request("GET", USERS, admin, null);
    assertEquals(200, restored.getStatusCode().value());
    assertOneLog(restored, "AUTHORIZATION", true);
    String stored =
        jdbc.queryForList("SELECT username,reason,request_path FROM authorization_logs").toString();
    assertFalse(stored.contains(PASSWORD));
    assertFalse(stored.contains(ADMIN_PASSWORD));
    assertFalse(stored.contains(admin));
    assertFalse(stored.contains("do-not-store-this-query"));
  }
}
