package com.municipal.rbaccore.config;

import com.municipal.rbaccore.infrastructure.cache.ProtectedCacheProjection;
import com.municipal.rbaccore.infrastructure.reactive.R2dbcIdentitySource;
import com.municipal.rbaccore.infrastructure.reactive.ReactiveIdentityHttp;
import com.municipal.rbaccore.infrastructure.reactive.ReactiveIdentityRouting;
import com.municipal.rbaccore.infrastructure.reactive.ReactiveRedisIdentityCache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.fullpower.application.auth.FullPowerReactiveIdentity;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.ReactiveIdentityUseCase;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import io.micrometer.core.instrument.MeterRegistry;
import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.pool.ConnectionPoolConfiguration;
import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.ConnectionFactoryOptions;
import io.r2dbc.spi.Option;
import jakarta.servlet.Filter;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletRegistrationBean;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/** 仅满血版同端口启用响应式读取，保留其他策略和所有写入的 JPA 装配。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.backend-strategy", havingValue = "fullpower")
public class FullPowerReactiveConfiguration {
  /** 将连接池包在专用资源中，避免把主应用误装配成只存在 R2DBC 数据源。 */
  static final class Databases implements AutoCloseable {
    private final ConnectionPool pool;
    private final R2dbcIdentitySource source;

    /** 连接池只服务一致性身份读，两个适配器使用同一个连接工厂。 */
    Databases(ConnectionPool pool, PersonnelProtection protection, MeterRegistry meters) {
      this.pool = pool;
      DefaultTransactionDefinition isolation = new DefaultTransactionDefinition();
      isolation.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
      R2dbcTransactionManager manager = new R2dbcTransactionManager(pool);
      this.source = new R2dbcIdentitySource(DatabaseClient.create(pool),
          TransactionalOperator.create(manager, isolation), protection, meters);
    }

    /** 应用停止时释放专用连接池。 */
    @Override
    public void close() {
      pool.dispose();
    }
  }

  /** 通过现有守卫已验证的 JDBC 目标定位相同的库，账号配置沿用当前数据源。 */
  @Bean
  @ConditionalOnProperty(name = "app.fullpower.reactive.enabled", havingValue = "true", matchIfMissing = true)
  Databases reactiveIdentityDatabases(Environment env, PersonnelProtection protection, MeterRegistry meters) {
    URI location = URI.create(env.getRequiredProperty("spring.datasource.url").substring(5));
    Duration timeout = duration(env, "app.fullpower.reactive.timeout", "3s");
    ConnectionFactoryOptions.Builder options = ConnectionFactoryOptions.builder()
        .option(ConnectionFactoryOptions.DRIVER, "mysql")
        .option(ConnectionFactoryOptions.HOST, location.getHost())
        .option(ConnectionFactoryOptions.PORT, location.getPort() < 0 ? 3306 : location.getPort())
        .option(ConnectionFactoryOptions.DATABASE, location.getPath().substring(1))
        .option(ConnectionFactoryOptions.USER, env.getRequiredProperty("spring.datasource.username"))
        .option(ConnectionFactoryOptions.PASSWORD, env.getProperty("spring.datasource.password", ""))
        .option(ConnectionFactoryOptions.CONNECT_TIMEOUT, timeout)
        .option(Option.valueOf("connectionTimeZone"), "UTC")
        .option(Option.valueOf("forceConnectionTimeZoneToSession"), true);
    applyConnectionSecurity(options, location, env.getProperty("app.fullpower.reactive.ssl-mode"));
    ConnectionFactory factory = ConnectionFactories.get(options.build());
    ConnectionPool pool = new ConnectionPool(ConnectionPoolConfiguration.builder(factory)
        .initialSize(0)
        .maxSize(env.getProperty("app.fullpower.reactive.pool-size", Integer.class, 10))
        .maxAcquireTime(timeout)
        .maxCreateConnectionTime(timeout)
        .maxIdleTime(Duration.ofMinutes(5))
        .build());
    meters.gauge("rbac.fullpower.reactive.connections", List.of(io.micrometer.core.instrument.Tag.of("state", "acquired")),
        pool, value -> value.getMetrics().orElseThrow().acquiredSize());
    meters.gauge("rbac.fullpower.reactive.connections", List.of(io.micrometer.core.instrument.Tag.of("state", "allocated")),
        pool, value -> value.getMetrics().orElseThrow().allocatedSize());
    meters.gauge("rbac.fullpower.reactive.connections", List.of(io.micrometer.core.instrument.Tag.of("state", "pending")),
        pool, value -> value.getMetrics().orElseThrow().pendingAcquireSize());
    return new Databases(pool, protection, meters);
  }

  /** 响应式应用用例使用产品同一令牌索引及数据库、缓存端口。 */
  @Bean
  @ConditionalOnProperty(
      name = "app.fullpower.reactive.enabled", havingValue = "true", matchIfMissing = true)
  ReactiveIdentityUseCase reactiveIdentityUseCase(
      Databases databases, Environment env, IdentityTokenStore tokens,
      ReactiveStringRedisTemplate redis, ObjectMapper mapper, PersonnelProtection protection,
      MeterRegistry meters) {
    ReactiveRedisIdentityCache cache = new ReactiveRedisIdentityCache(
        env.getProperty("app.cache.enabled", Boolean.class, false),
        env.getProperty("app.cache.namespace", "rbac"),
        Duration.ofSeconds(env.getProperty("app.cache.ttl-seconds", Long.class, 60L)),
        duration(env, "spring.data.redis.timeout", "500ms"), redis,
        new ProtectedCacheProjection(mapper, protection), meters);
    return new FullPowerReactiveIdentity(tokens, databases.source, cache);
  }

  /** 只有选定的两个 GET 由响应式入口处理，原 MVC 负责其余请求。 */
  @Bean
  @ConditionalOnProperty(
      name = "app.fullpower.reactive.enabled", havingValue = "true", matchIfMissing = true)
  FilterRegistrationBean<Filter> fullPowerReactiveIdentityRouting(
      Databases databases, Environment env, ReactiveIdentityUseCase useCase, AuditWriter audit,
      ObjectMapper mapper, MeterRegistry meters, DispatcherServletRegistrationBean dispatcher) {
    boolean externalEnabled = env.getProperty("app.identity.enabled", Boolean.class, false);
    List<String> origins = Arrays.stream(env.getProperty("app.identity.allowed-origins", String[].class,
        new String[0])).filter(value -> !value.isBlank()).toList();
    ReactiveIdentityHttp handler = new ReactiveIdentityHttp(useCase, databases.source, origins,
        duration(env, "app.fullpower.reactive.timeout", "3s"), audit, mapper, meters);
    FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>(
        new ReactiveIdentityRouting(handler, dispatcher.getServletName(), externalEnabled));
    registration.addUrlPatterns(ReactiveIdentityRouting.MANAGEMENT);
    if (externalEnabled) registration.addUrlPatterns(ReactiveIdentityRouting.EXTERNAL);
    registration.setOrder(Ordered.LOWEST_PRECEDENCE - 1);
    registration.setAsyncSupported(true);
    return registration;
  }

  /** 将现行 JDBC 的 TLS 与 RSA 登录参数映射到同一个 MySQL 连接目标。 */
  private void applyConnectionSecurity(
      ConnectionFactoryOptions.Builder options, URI jdbc, String override) {
    Map<String, String> settings = Arrays.stream(
            jdbc.getRawQuery() == null ? new String[0] : jdbc.getRawQuery().split("&"))
        .map(parameter -> parameter.split("=", 2))
        .filter(parts -> parts.length == 2)
        .collect(Collectors.toMap(parts -> parts[0],
            parts -> URLDecoder.decode(parts[1], StandardCharsets.UTF_8), (previous, last) -> last));
    String mode = override != null ? override : settings.get("sslMode");
    if (mode == null) {
      if (Boolean.parseBoolean(settings.get("verifyServerCertificate"))) mode = "VERIFY_CA";
      else if (Boolean.parseBoolean(settings.get("requireSSL"))) mode = "REQUIRED";
    }
    if (mode != null) options.option(Option.valueOf("sslMode"), mode);

  }

  /** 运行配置接受 Spring 常见的毫秒和秒表示。 */
  private Duration duration(Environment environment, String key, String defaultValue) {
    return DurationStyle.detectAndParse(environment.getProperty(key, defaultValue));
  }
}
