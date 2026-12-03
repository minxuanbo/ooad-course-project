package com.municipal.rbaccore.r02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/** 两个登录入口共用账号和口令等价类，以及拒绝审计断言。 */
final class LoginRejectionFixture {
  private LoginRejectionFixture() {}

  /** 同一组输入分别用于 account 和 username，保留各入口需要的其他字段。 */
  static List<InputCase> fieldCases(Map<String, Object> valid, String accountField) {
    List<InputCase> cases = new ArrayList<>();
    for (String field : List.of(accountField, "password")) {
      Map<String, Object> missing = new LinkedHashMap<>(valid);
      missing.remove(field);
      cases.add(new InputCase(missing, 400));
      cases.add(withField(valid, field, null, 400));
      for (Object invalid : List.of(123, false, List.of("text"), Map.of(), "")) {
        cases.add(withField(valid, field, invalid, 400));
      }
    }
    cases.add(withField(valid, accountField, " ", 400));
    cases.add(withField(valid, accountField, "x".repeat(101), 400));
    cases.add(withField(valid, "password", "x".repeat(201), 400));
    for (String account : List.of("x", "x".repeat(100))) {
      cases.add(withField(valid, accountField, account, 401));
    }
    for (String password : List.of("x", "x".repeat(200), " ")) {
      cases.add(withField(valid, "password", password, 401));
    }
    return cases;
  }

  /** 核对稳定错误、无令牌，以及按请求标识读回唯一的拒绝审计行。 */
  static void assertRejected(
      JdbcTemplate jdbc,
      ResponseEntity<?> response,
      JsonNode body,
      int status,
      String path,
      String application) {
    String code = status == 401 ? "LOGIN_FAILED" : "INVALID_ARGUMENT";
    assertEquals(status, response.getStatusCode().value());
    assertNotNull(body);
    assertEquals(code, body.path("code").asText());
    assertTrue(body.path("data").isNull());
    assertFalse(body.has("token"));
    assertFalse(body.has("accessToken"));
    String requestId = response.getHeaders().getFirst("X-Request-Id");
    assertNotNull(requestId);
    assertEquals(requestId, body.path("requestId").asText());
    List<Map<String, Object>> records =
        jdbc.queryForList(
            "SELECT event_type,allowed,http_status,reason,app_code,http_method,request_path"
                + " FROM authorization_logs WHERE request_id=?",
            requestId);
    assertEquals(1, records.size());
    Map<String, Object> record = records.getFirst();
    assertEquals("LOGIN_FAILED", record.get("event_type"));
    assertEquals(false, record.get("allowed"));
    assertEquals(status, record.get("http_status"));
    assertEquals(code, record.get("reason"));
    assertEquals(application, record.get("app_code"));
    assertEquals("POST", record.get("http_method"));
    assertEquals(path, record.get("request_path"));
  }

  /** 单独替换一个字段，以便每次请求只验证一项输入类别。 */
  private static InputCase withField(
      Map<String, Object> valid, String field, Object value, int status) {
    Map<String, Object> payload = new LinkedHashMap<>(valid);
    payload.put(field, value);
    return new InputCase(payload, status);
  }

  /** 一个登录请求和对应的拒绝状态。 */
  record InputCase(Map<String, Object> payload, int status) {}
}
