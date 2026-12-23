package com.municipal.rbaccore.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.port.error.ImportException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

/** 破坏性夹具必须在建连接前核实测试库、拓扑和地址。 */
class R43AuditDatabaseGuardTest {
  /** 合法库名无法抵消不安全的连接串。 */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "invalid",
        "mongodb://localhost:27017/?replicaSet=rbac-audit",
        "mongodb://localhost:27017/?directConnection=true&replicaSet=other",
        "mongodb://localhost:27017,localhost:27018/?replicaSet=rbac-audit",
        "mongodb://other.invalid:27017/?directConnection=true&replicaSet=rbac-audit"
      })
  @DisplayName("TC-R43 审计夹具拒绝错误连接串和非本机专用副本集")
  void R43_refusesUnsafeAuditURI(String uri) {
    MockEnvironment env =
        new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:mysql://127.0.0.1:3306/rbac_core_t05_test")
            .withProperty("spring.data.mongodb.database", "rbac_audit_t05_test")
            .withProperty("spring.data.mongodb.uri", uri)
            .withProperty("spring.jpa.hibernate.ddl-auto", "validate")
            .withProperty("rbac.initialize", "false");
    env.setActiveProfiles("core-http-test");
    assertThrows(ImportException.class, () -> RuntimeConfiguration.databaseGuard(env));
  }
}
