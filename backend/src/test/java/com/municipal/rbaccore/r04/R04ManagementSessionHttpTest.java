package com.municipal.rbaccore.r04;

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
import org.springframework.test.context.ActiveProfiles;

/** 核对管理端身份会话及退出协议。 */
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
class R04ManagementSessionHttpTest extends ManagementHttpFixture {
  /** 真实管理登录返回JWT，并在同会话正常访问后立即执行退出撤销。 */
  @Test
  @DisplayName("TC-R04 管理端使用身份 JWT 且退出即时失效")
  void R04_ManagementHttpUsesJwt() throws Exception {
    JsonNode login = loginData("admin", ADMIN_PASSWORD);
    String raw = login.get("token").asText();
    String[] parts = raw.split("\\.");
    assertEquals(3, parts.length, "管理HTTP必须返回标准JWT");
    JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
    assertEquals(Long.toString(id("admin")), claims.get("sub").asText());
    assertEquals(
        "rbac",
        claims.get("aud").isArray()
            ? claims.get("aud").get(0).asText()
            : claims.get("aud").asText());
    assertFalse(claims.has("roles"));
    assertFalse(claims.has("permissions"));
    String header = "Bearer " + raw;
    assertEquals(200, request("GET", ME, header, null).getStatusCode().value());
    assertEquals(200, request("POST", LOGOUT, header, null).getStatusCode().value());
    assertEquals(401, request("GET", ME, header, null).getStatusCode().value());
  }
}
