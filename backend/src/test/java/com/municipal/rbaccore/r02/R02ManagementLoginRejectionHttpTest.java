package com.municipal.rbaccore.r02;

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

/** 核对管理端无效凭据的拒绝响应。 */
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
class R02ManagementLoginRejectionHttpTest extends ManagementHttpFixture {
  /** 未知账号应进入正式登录校验并返回统一失败，不能缺失实际Controller。 */
  @Test
  @DisplayName("TC-R02 实际HTTP未知账号统一返回401 LOGIN_FAILED")
  void R02_RejectsUnknownAccountThroughRealHttp() {
    ResponseEntity<Map> response =
        http.postForEntity(
            LOGIN,
            Map.of("account", "unknown-t05-account", "password", "test-password"),
            Map.class);
    assertEquals(401, response.getStatusCode().value());
    assertEquals("LOGIN_FAILED", response.getBody().get("code"));
  }

  /** 停用、错误口令和未知输入统一401，旧身份也按当前状态重新检查。 */
  @Test
  @DisplayName("TC-R02 停用及错误口令统一401，已有Bearer立即失效")
  void R02_DisabledAndWrongPasswordAreUniform() throws Exception {
    String token = token("SG000001", PASSWORD);
    String phone =
        jdbc.queryForObject("SELECT phone FROM users WHERE username='SG000001'", String.class);
    try {
      jdbc.update("UPDATE users SET enabled=0 WHERE username='SG000001'");
      assertEquals(401, request("GET", ME, token, null).getStatusCode().value());
      for (String account : List.of("SG000001", phone)) {
        ResponseEntity<String> disabled =
            request("POST", LOGIN, null, Map.of("account", account, "password", PASSWORD));
        assertEquals(401, disabled.getStatusCode().value());
        assertEquals("LOGIN_FAILED", body(disabled).get("code").asText());
      }
    } finally {
      jdbc.update("UPDATE users SET enabled=1 WHERE username='SG000001'");
    }
    for (String account : List.of("SG000001", phone, "00999999999999999")) {
      ResponseEntity<String> wrong =
          request("POST", LOGIN, null, Map.of("account", account, "password", "wrong-password"));
      assertEquals(401, wrong.getStatusCode().value());
      assertEquals("LOGIN_FAILED", body(wrong).get("code").asText());
    }
    assertEquals(200, request("POST", LOGOUT, token, null).getStatusCode().value());
    assertEquals(401, request("GET", ME, token, null).getStatusCode().value());
  }

  /** 登录格式错误和合法但不匹配的凭据使用不同响应。 */
  @Test
  @DisplayName("TC-R02 登录字段分别检查必填、类型、长度及凭据原值")
  void R02_ValidatesLoginInput() throws Exception {
    Map<String, Object> valid = Map.of("account", "SG000001", "password", PASSWORD);
    for (String field : List.of("account", "password")) {
      Map<String, Object> missing = new LinkedHashMap<>(valid);
      missing.remove(field);
      assertLoginError(missing, 400);
      for (Object invalid : List.of(123, false, List.of("text"), Map.of(), "")) {
        Map<String, Object> input = new LinkedHashMap<>(valid);
        input.put(field, invalid);
        assertLoginError(input, 400);
      }
      missing.put(field, null);
      assertLoginError(missing, 400);
    }
    assertLoginError(Map.of("account", " ", "password", PASSWORD), 400);
    assertLoginError(Map.of("account", "a".repeat(101), "password", PASSWORD), 400);
    assertLoginError(Map.of("account", "SG000001", "password", "a".repeat(201)), 400);
    assertLoginError(Map.of("account", "x", "password", PASSWORD), 401);
    assertLoginError(Map.of("account", "x".repeat(100), "password", PASSWORD), 401);
    assertLoginError(Map.of("account", "SG000001", "password", "x"), 401);
    assertLoginError(Map.of("account", "SG000001", "password", "x".repeat(200)), 401);
    assertLoginError(Map.of("account", "SG000001", "password", " "), 401);
  }
}
