package com.municipal.rbaccore.r01;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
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

/** 核对管理端登录标识和返回身份。 */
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
class R01ManagementLoginHttpTest extends ManagementHttpFixture {
  /** 工号和手机号返回同一安全身份，正式调用实际执行CloneFactory映射。 */
  @Test
  @DisplayName("TC-R01 工号与手机号登录返回同一主体及会话权限")
  void R01_DualLoginReturnsSameIdentity() throws Exception {
    JsonNode byNumber = loginData("SG000001", PASSWORD);
    String phone =
        jdbc.queryForObject("SELECT phone FROM users WHERE username='SG000001'", String.class);
    JsonNode byPhone = loginData(phone, PASSWORD);
    assertEquals(byNumber.get("user"), byPhone.get("user"));
    String numberToken = "Bearer " + byNumber.get("token").asText();
    String phoneToken = "Bearer " + byPhone.get("token").asText();
    assertStoredIdentity(byNumber.get("user"), "SG000001");
    assertStoredIdentity(byPhone.get("user"), "SG000001");
    ResponseEntity<String> me = request("GET", ME, numberToken, null);
    assertEquals(200, me.getStatusCode().value());
    assertStoredIdentity(body(me).get("data").get("user"), "SG000001");
    assertEquals(
        body(request("GET", PERMISSIONS, numberToken, null)).get("data"),
        body(request("GET", PERMISSIONS, phoneToken, null)).get("data"));
    assertEquals(
        body(request("GET", TREE, numberToken, null)).get("data"),
        body(request("GET", TREE, phoneToken, null)).get("data"));
    assertEquals(43200, byNumber.get("expiresIn").asInt());
    assertEquals(9, byNumber.get("user").size());
    assertFalse(byNumber.toString().contains("passwordHash"));
    assertFalse(byNumber.get("user").has("phone"));
    assertFalse(byNumber.get("user").has("employeeNo"));
  }

  /** 同用户双字段同值允许，缺手机号保留工号入口，跨用户歧义不得任选一人。 */
  @Test
  @DisplayName("TC-R01 手机号缺失、同值、跨用户碰撞及前导零边界")
  void R01_IdentifierBoundaries() throws Exception {
    String original =
        jdbc.queryForObject("SELECT phone FROM users WHERE username='SG000001'", String.class);
    try {
      jdbc.update("UPDATE users SET phone=NULL WHERE username='SG000001'");
      assertEquals(id("SG000001"), loginData("SG000001", PASSWORD).get("user").get("id").asLong());
      assertEquals(
          401,
          request("POST", LOGIN, null, Map.of("account", original, "password", PASSWORD))
              .getStatusCode()
              .value());
      jdbc.update("UPDATE users SET phone=username WHERE username='SG000001'");
      assertEquals(id("SG000001"), loginData("SG000001", PASSWORD).get("user").get("id").asLong());
    } finally {
      jdbc.update("UPDATE users SET phone=? WHERE username='SG000001'", original);
    }
    long collision = fixture("t05-collision", "SG000001", "employee", PASSWORD);
    try {
      assertEquals(
          401,
          request("POST", LOGIN, null, Map.of("account", "SG000001", "password", PASSWORD))
              .getStatusCode()
              .value());
    } finally {
      removeFixture(collision);
    }
    long leading = fixture("0003", "00123456789", "company-leader", " spaced password ");
    try {
      assertEquals(leading, loginData("0003", " spaced password ").get("user").get("id").asLong());
      assertEquals(
          leading, loginData("00123456789", " spaced password ").get("user").get("id").asLong());
      assertEquals(
          401,
          request("POST", LOGIN, null, Map.of("account", "3", "password", " spaced password "))
              .getStatusCode()
              .value());
      assertEquals(
          401,
          request("POST", LOGIN, null, Map.of("account", "0003", "password", "spaced password"))
              .getStatusCode()
              .value());
    } finally {
      removeFixture(leading);
    }
  }
}
