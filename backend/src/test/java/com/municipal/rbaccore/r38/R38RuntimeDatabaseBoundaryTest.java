package com.municipal.rbaccore.r38;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.error.ImportException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

/** 在建立连接前检查运行配置与测试专库的边界。 */
class R38RuntimeDatabaseBoundaryTest {
  /** 每种测试配置仅接受本机的指定专库，库名、主机和配置都参与判断。 */
  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "core-http-test, rbac_core_t05_test, rbac_core_t07_test",
    "core-resource-test, rbac_core_t07_test, rbac_core_t05_test",
    "core-role-test, rbac_core_t09_test, rbac_core_t11_test",
    "core-user-test, rbac_core_t11_test, rbac_core_t09_test"
  })
  @DisplayName("TC-R38 隔离库与测试配置必须匹配")
  void R38_RequiresMatchingIsolatedDatabase(String profile, String database, String otherDatabase) {
    assertDoesNotThrow(() -> RuntimeConfiguration.databaseGuard(environment("localhost", database, profile)));
    assertUnsafe(environment("127.0.0.1", "rbac_core", profile));
    assertUnsafe(environment("127.0.0.1", otherDatabase, profile));
    assertUnsafe(environment("db.example", database, profile));
    assertUnsafe(environment("127.0.0.1", database));
    assertUnsafe(environment("127.0.0.1", database, profile)
        .withProperty("spring.data.mongodb.database", "rbac_audit"));
    assertUnsafe(environment("127.0.0.1", database, profile)
        .withProperty("spring.data.mongodb.uri",
            "mongodb://db.example:27017/?directConnection=true&replicaSet=rbac-audit"));
  }

  /** 生产配置接入明确的产品库，必须关闭自动执行 SQL 和旧初始化。 */
  @Test
  @DisplayName("TC-R38 产品仅校验数据库结构")
  void R38_ProductionOnlyValidatesSchema() {
    MockEnvironment production = environment("db.example", "rbac_core");
    assertDoesNotThrow(() -> RuntimeConfiguration.databaseGuard(production));
    assertUnsafe(environment("db.example", "rbac").withProperty("spring.sql.init.mode", "never"));
    assertUnsafe(environment("db.example", "rbac_core").withProperty("spring.sql.init.mode", "always"));
  }

  /** 两类上下文都拒绝旧初始化与不同的 DDL 策略。 */
  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "spring.jpa.hibernate.ddl-auto, create-drop",
    "rbac.initialize, true"
  })
  @DisplayName("TC-R38 拒绝自动 DDL 和旧初始化")
  void R38_RejectsAutomaticSchemaChanges(String key, String value) {
    assertUnsafe(environment("db.example", "rbac_core").withProperty(key, value));
    assertUnsafe(environment("127.0.0.1", "rbac_core_t09_test", "core-role-test")
        .withProperty(key, value));
  }

  /** 验证配置守卫给出稳定的业务错误码。 */
  private void assertUnsafe(MockEnvironment environment) {
    ImportException failure = assertThrows(
        ImportException.class, () -> RuntimeConfiguration.databaseGuard(environment));
    assertEquals("IMPORT_DATABASE_UNSAFE", failure.getCode());
  }

  /** 构造属性用于检查守卫，不需要创建数据源。 */
  private MockEnvironment environment(String host, String database, String... profiles) {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:mysql://" + host + ":3317/" + database)
            .withProperty("spring.data.mongodb.database",
                database.replace("rbac_core_", "rbac_audit_"))
            .withProperty("spring.data.mongodb.uri",
                "mongodb://127.0.0.1:27017/?directConnection=true&replicaSet=rbac-audit")
            .withProperty("spring.jpa.hibernate.ddl-auto", "validate")
            .withProperty("spring.sql.init.mode", "never")
            .withProperty("rbac.initialize", "false");
    environment.setActiveProfiles(profiles);
    return environment;
  }
}
