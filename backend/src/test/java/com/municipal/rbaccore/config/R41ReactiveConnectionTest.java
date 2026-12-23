package com.municipal.rbaccore.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.ReactiveIdentityUseCase;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.r2dbc.spi.ConnectionFactoryOptions;
import io.r2dbc.spi.Option;
import java.net.URI;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletRegistrationBean;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

/** 核对 JDBC 与响应式连接配置的一致性，不连接外部数据库。 */
class R41ReactiveConnectionTest {
  private static final String MANAGEMENT_ME = "/api/me";

  private final FullPowerReactiveConfiguration config = new FullPowerReactiveConfiguration();

  /** 读取实际传给驱动的连接选项。 */
  private Object mode(String suffix, String override) {
    ConnectionFactoryOptions.Builder options = ConnectionFactoryOptions.builder();
    ReflectionTestUtils.invokeMethod(
        config,
        "applyConnectionSecurity",
        options,
        URI.create("mysql://127.0.0.1/demo" + suffix),
        override);
    return options.build().getValue(Option.valueOf("sslMode"));
  }

  /** 重复的参数取最后一个，环境显式配置优先。 */
  @Test
  @DisplayName("TC-R41 响应式连接保留证书验证与传输要求")
  void R41_preservesConnectionOptions() {
    assertNull(mode("", null));
    assertEquals("VERIFY_CA", mode("?verifyServerCertificate=true&requireSSL=true", null));
    assertEquals("REQUIRED", mode("?flag&requireSSL=true", null));
    assertEquals("VERIFY_IDENTITY", mode("?sslMode=REQUIRED&sslMode=VERIFY_IDENTITY", null));
    assertEquals("VERIFY_CA", mode("?sslMode=REQUIRED", "VERIFY_CA"));
  }

  /** 未指定端口时可装配空闲池，空白来源不应引入额外路由。 */
  @Test
  @DisplayName("TC-R41 默认端口可装配，未开启的外部路径保留在 MVC")
  void R41_registersOnlyManagementRoute() {
    MockEnvironment env =
        new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:mysql://127.0.0.1/demo")
            .withProperty("spring.datasource.username", "test")
            .withProperty("app.identity.allowed-origins", "https://unit.example, ,");
    SimpleMeterRegistry meters = new SimpleMeterRegistry();
    try (FullPowerReactiveConfiguration.Databases databases =
        config.reactiveIdentityDatabases(env, mock(PersonnelProtection.class), meters)) {
      assertEquals(
          Set.of(MANAGEMENT_ME),
          config
              .fullPowerReactiveIdentityRouting(
                  databases,
                  env,
                  mock(ReactiveIdentityUseCase.class),
                  mock(AuditWriter.class),
                  new ObjectMapper(),
                  meters,
                  mock(DispatcherServletRegistrationBean.class))
              .getUrlPatterns());
      assertEquals(
          0,
          meters
              .get("rbac.fullpower.reactive.connections")
              .tag("state", "acquired")
              .gauge()
              .value());
    }
  }
}
