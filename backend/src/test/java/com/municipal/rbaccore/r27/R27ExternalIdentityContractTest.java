package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证外部权限查询只记录一次真实鉴权结果。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R27ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 权限查询的真假结果都须留痕，HTTP成功不能被当成有权或业务已成功。 */
  @Test
  @DisplayName("TC-R27 短码及operationId查询各记录一次真实权限结果且保持HTTP200")
  void R27_PermissionQueriesRecordTheirDecision() {
    String token = courseLogin();
    for (String path : List.of(PERMISSION_QUERY, API_AUTHORITY)) {
      for (boolean enabled : List.of(true, false)) {
        jdbc.update("UPDATE api_resources SET enabled=? WHERE id=100", enabled);
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM authorization_logs", Long.class);
        assertEquals(
            enabled, request(path, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
        assertEquals(
            before + 1, jdbc.queryForObject("SELECT COUNT(*) FROM authorization_logs", Long.class));
        Map<String, Object> log =
            jdbc.queryForMap(
                "SELECT event_type,app_code,user_id,allowed,http_status,reason FROM"
                    + " authorization_logs ORDER BY id DESC LIMIT 1");
        assertEquals("PERMISSION_CHECK", log.get("event_type"));
        assertEquals("course-project-management", log.get("app_code"));
        assertEquals(2L, ((Number) log.get("user_id")).longValue());
        assertEquals(enabled, log.get("allowed"));
        assertEquals(200, log.get("http_status"));
        assertEquals(enabled ? "OK" : "PERMISSION_NOT_GRANTED", log.get("reason"));
      }
    }
  }
}
