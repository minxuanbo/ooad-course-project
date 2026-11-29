package com.municipal.rbaccore.r36;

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

/** 核对固定接口契约和共享错误协议。 */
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
class R36HttpRouteErrorTest extends ManagementHttpFixture {
  /** 路由层404/405沿统一信封返回，错误码和请求号必须符合公开契约。 */
  @Test
  @DisplayName("TC-R36 未知接口和错误HTTP方法返回声明的404/405错误码")
  void R36_routingErrorsMatchContract() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    ResponseEntity<String> missing = request("GET", UNKNOWN_ENDPOINT, admin, null);
    ResponseEntity<String> unsupported = request("PUT", LOGIN, admin, Map.of());
    assertEquals(404, missing.getStatusCode().value());
    assertEquals("ENDPOINT_NOT_FOUND", body(missing).get("code").asText());
    assertEquals(405, unsupported.getStatusCode().value());
    assertEquals("METHOD_NOT_ALLOWED", body(unsupported).get("code").asText());
    for (ResponseEntity<String> response : List.of(missing, unsupported)) {
      assertTrue(body(response).get("data").isNull());
      String requestId = body(response).get("requestId").asText();
      assertFalse(requestId.isBlank());
      assertEquals(response.getHeaders().getFirst("X-Request-Id"), requestId);
    }
  }
}
