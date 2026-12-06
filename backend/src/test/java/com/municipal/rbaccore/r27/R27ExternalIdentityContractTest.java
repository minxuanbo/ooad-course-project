package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 按请求核对外部登录、认证拒绝及权限查询写入的实际审计结果。 */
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
  private static final String COURSE_SYSTEM = "course-project-management";

  /** 成功登录保存经过验证的主体，无效会话不应留下虚假的应用或人员归属。 */
  @Test
  @DisplayName("TC-R27 外部登录成功及无效 Bearer 拒绝各持久化一条对应请求的审计")
  void R27_RecordsExternalLoginAndInvalidSessionByRequestId() {
    ResponseEntity<JsonNode> login = http.exchange(
        LOGIN,
        HttpMethod.POST,
        new HttpEntity<>(Map.of(
            "username", "r29-employee",
            "password", PASSWORD,
            "systems", List.of(COURSE_SYSTEM))),
        JsonNode.class);
    assertEquals(200, login.getStatusCode().value());
    assertFalse(login.getBody().path("accessToken").asText().isBlank());
    Map<String, Object> success = auditEvent(login);
    assertEquals("LOGIN_SUCCESS", success.get("event_type"));
    assertEquals(COURSE_SYSTEM, success.get("app_code"));
    assertEquals(2L, ((Number) success.get("user_id")).longValue());
    assertEquals(true, success.get("allowed"));
    assertEquals(200, success.get("http_status"));
    assertEquals("OK", success.get("reason"));
    assertEquals(LOGIN, success.get("request_path"));

    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth("invalid-external-session");
    ResponseEntity<JsonNode> rejection = http.exchange(
        ME, HttpMethod.GET, new HttpEntity<Void>(headers), JsonNode.class);
    assertEquals(401, rejection.getStatusCode().value());
    assertEquals("SESSION_INVALID", rejection.getBody().path("code").asText());
    Map<String, Object> denied = auditEvent(rejection);
    assertEquals("UNAUTHENTICATED", denied.get("event_type"));
    assertNull(denied.get("user_id"));
    assertEquals(false, denied.get("allowed"));
    assertEquals(401, denied.get("http_status"));
    assertEquals("SESSION_INVALID", denied.get("reason"));
    assertEquals(ME, denied.get("request_path"));
  }

  /** 只按该响应的请求编号读取持久化结果，同时检查是否重记。 */
  private Map<String, Object> auditEvent(ResponseEntity<?> response) {
    String requestId = response.getHeaders().getFirst("X-Request-Id");
    assertNotNull(requestId);
    List<Map<String, Object>> rows = jdbc.queryForList(
        "SELECT event_type,app_code,user_id,allowed,http_status,reason,request_path"
            + " FROM authorization_logs WHERE request_id=?",
        requestId);
    assertEquals(1, rows.size());
    return rows.getFirst();
  }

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
