package com.municipal.rbaccore.r35;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.bootstrap.BootstrapReport;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对首次授权和回执重用。 */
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
class R35BootstrapAuthorizationHttpTest extends ManagementHttpFixture {
  /** 回执存在也要核实当前来源，不能将损坏数据解释为重新初始化的依据。 */
  @Test
  @DisplayName("TC-R35 首次授权预检对来源损坏稳定拒绝，独立管理员名来自实际来源")
  void R35_BootstrapPreflightRejectsStoredSourceDrift() {
    assertEquals("admin", bootstrap.initialAdminUsername());
    List<String> mutations =
        List.of(
            "DELETE FROM import_sources WHERE source_type='EMPLOYEE' AND source_key='SG000001'",
            "UPDATE import_sources SET file_sha256=REPEAT('b',64) WHERE source_type='EMPLOYEE' AND"
                + " source_key='SG000001'",
            "UPDATE import_sources SET source_row=999999 WHERE source_type='EMPLOYEE' AND"
                + " source_key='SG000001'",
            "UPDATE import_sources SET source_json='not-json' WHERE source_type='EMPLOYEE' AND"
                + " source_key='SG000001'",
            "UPDATE users SET username='r06-renamed-source' WHERE username='SG000001'",
            "UPDATE import_sources SET source_type='EMPLOYEE' WHERE source_type='BOOTSTRAP'");
    for (String sql : mutations) {
      new TransactionTemplate(transactions)
          .executeWithoutResult(
              status -> {
                jdbc.update(sql);
                assertEquals(
                    "BOOTSTRAP_CONFLICT",
                    assertThrows(
                            BusinessException.class,
                            () -> bootstrap.preview(TestProjectPaths.sources()))
                        .getCode(),
                    sql);
                status.setRollbackOnly();
              });
    }
  }

  /** 已执行回执防止重授，后续人工撤回与资源停用不能被启动修复。 */
  @Test
  @DisplayName("TC-R35 批量初始化重复执行保留人工撤权和资源调整")
  void R35_DoesNotRestoreAdjustedGrants() {
    long roleId =
        jdbc.queryForObject(
            "SELECT role_id FROM user_roles WHERE user_id=?", Long.class, departmentManagerId);
    try {
      jdbc.update("DELETE FROM user_roles WHERE user_id=?", departmentManagerId);
      jdbc.update("UPDATE permissions SET enabled=0 WHERE code='rbac.users.disable'");
      BootstrapReport report = bootstrap.initialize(TestProjectPaths.sources());
      assertTrue(report.alreadyInitialized());
      assertEquals(0, report.createdAssignments());
      assertEquals(
          0,
          jdbc.queryForObject(
              "SELECT count(*) FROM user_roles WHERE user_id=?",
              Integer.class,
              departmentManagerId));
      assertEquals(
          false,
          jdbc.queryForObject(
              "SELECT enabled FROM permissions WHERE code='rbac.users.disable'", Boolean.class));
    } finally {
      jdbc.update(
          "INSERT IGNORE INTO user_roles(user_id,role_id) VALUES(?,?)",
          departmentManagerId,
          roleId);
      jdbc.update("UPDATE permissions SET enabled=1 WHERE code='rbac.users.disable'");
    }
  }
}
