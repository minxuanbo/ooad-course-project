package com.municipal.rbaccore.r38;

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

/** 核对运行环境和内部健康信息。 */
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
class R38ManagementHealthHttpTest extends ManagementHttpFixture {
  /** R34内部运维协议保持原始JSON和Prometheus文本，不能套用业务响应包装。 */
  @Test
  @DisplayName("TC-R38 内部健康与Prometheus保留标准响应协议")
  void R38_InternalOperationsKeepNativeResponse() throws Exception {
    ResponseEntity<String> health = http.getForEntity(ACTUATOR_HEALTH, String.class);
    assertEquals(200, health.getStatusCode().value());
    JsonNode status = json.readTree(health.getBody());
    assertEquals("UP", status.path("status").asText());
    assertFalse(status.has("data"));
    ResponseEntity<String> metrics = http.getForEntity(ACTUATOR_METRICS, String.class);
    assertEquals(200, metrics.getStatusCode().value());
    assertTrue(metrics.getBody().contains("# HELP"));
    assertFalse(metrics.getBody().stripLeading().startsWith("{"));
  }
}
