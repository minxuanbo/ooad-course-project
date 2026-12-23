package com.municipal.rbaccore.r36;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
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
class R36BootstrapAuthorizationHttpTest extends ManagementHttpFixture {
  @Autowired
  private PasswordEncoder passwordEncoder;

  /** 首次授权把资料编辑作为独立按钮，只交给系统管理员。 */
  @Test
  @DisplayName("TC-R36 人员管理菜单下的编辑按钮初始仅授予系统管理员")
  void R36_initialProfileGrantIsLimitedToSystemAdministrator() {
    assertEquals(
        List.of("system-admin"),
        jdbc.queryForList(
            "SELECT r.code FROM role_permissions rp JOIN roles r ON r.id=rp.role_id"
                + " JOIN permissions p ON p.id=rp.permission_id"
                + " JOIN permissions menu ON menu.id=p.parent_id"
                + " WHERE p.code='rbac.users.profile.write' AND p.type='BUTTON'"
                + " AND menu.code='rbac.workspace' AND menu.type='MENU'",
            String.class));
  }

  /** 回执存在也要核实当前来源，不能将损坏数据解释为重新初始化的依据。 */
  @Test
  @DisplayName("TC-R36 首次授权预检对来源损坏稳定拒绝，独立管理员名来自实际来源")
  void R36_BootstrapPreflightRejectsStoredSourceDrift() {
    assertEquals("admin", bootstrap.initialAdminUsername());
    List<String> mutations =
        List.of(
            "DELETE FROM import_sources WHERE source_type='EMPLOYEE' AND source_key='SG000001'",
            "UPDATE import_sources SET file_sha256=REPEAT('b',64) WHERE source_type='EMPLOYEE' AND"
                + " source_key='SG000001'",
            "UPDATE import_sources SET source_row=999999 WHERE source_type='EMPLOYEE' AND"
                + " source_key='SG000001'",
            "UPDATE import_sources SET source_json='" + protection.encrypt("personnel-source", "not-json") + "' WHERE source_type='EMPLOYEE' AND"
                + " source_key='SG000001'",
            "UPDATE import_sources SET source_type='EMPLOYEE' WHERE source_type='BOOTSTRAP'");
    for (String sql : mutations) {
      assertBootstrapConflict(() -> jdbc.update(sql), sql);
    }
    long employeeId =
        jdbc.queryForObject("SELECT id FROM users WHERE username='SG000001'", Long.class);
    assertBootstrapConflict(
        () -> fixtureData().username(employeeId, "r05-renamed-source"), "来源工号漂移");
  }

  /** 在独立的回滚事务中验证预检拒绝每一种来源漂移。 */
  private void assertBootstrapConflict(Runnable mutation, String scenario) {
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              mutation.run();
              assertEquals(
                  "BOOTSTRAP_CONFLICT",
                  assertThrows(
                          BusinessException.class,
                          () -> bootstrap.preview(TestProjectPaths.sources()))
                      .getCode(),
                  scenario);
              status.setRollbackOnly();
            });
  }

  /** 匹配回执仍保留后来提交的账号、角色及资源调整。 */
  @Test
  @DisplayName("TC-R36 重复授权保留已调整的口令、启停、部门、角色和资源")
  void R36_DoesNotRestoreAdjustedGrants() {
    long roleId =
        jdbc.queryForObject(
            "SELECT role_id FROM user_roles WHERE user_id=?", Long.class, departmentManagerId);
    String personQuery = "SELECT password_hash,enabled,department_id FROM users WHERE id=?";
    Map<String, Object> original = jdbc.queryForMap(personQuery, departmentManagerId);
    long root =
        jdbc.queryForObject(
            "SELECT department_id FROM import_sources"
                + " WHERE source_type='ORGANIZATION' AND source_key='总公司'",
            Long.class);
    assertNotEquals(root, ((Number) original.get("department_id")).longValue());
    String adjustedHash = passwordEncoder.encode("r31-fixture-updated-password");
    try {
      jdbc.update(
          "UPDATE users SET password_hash=?,enabled=0,department_id=? WHERE id=?",
          adjustedHash,
          root,
          departmentManagerId);
      fixtureData().person(departmentManagerId);
      jdbc.update("DELETE FROM user_roles WHERE user_id=?", departmentManagerId);
      fixtureData().userRoles(departmentManagerId);
      jdbc.update("UPDATE permissions SET enabled=0 WHERE code='rbac.users.disable'");
      BootstrapReport report = bootstrap.initialize(TestProjectPaths.sources());
      assertTrue(report.alreadyInitialized());
      assertEquals(0, report.createdAssignments());
      Map<String, Object> preserved = jdbc.queryForMap(personQuery, departmentManagerId);
      assertTrue(adjustedHash.equals(preserved.get("password_hash")), "重跑保留调整后的口令哈希");
      assertEquals(false, preserved.get("enabled"));
      assertEquals(root, ((Number) preserved.get("department_id")).longValue());
      assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM bootstrap_receipts", Integer.class));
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
          "UPDATE users SET password_hash=?,enabled=?,department_id=? WHERE id=?",
          original.get("password_hash"),
          original.get("enabled"),
          original.get("department_id"),
          departmentManagerId);
      fixtureData().person(departmentManagerId);
      jdbc.update(
          "INSERT IGNORE INTO user_roles(user_id,role_id) VALUES(?,?)",
          departmentManagerId,
          roleId);
      fixtureData().userRoles(departmentManagerId);
      jdbc.update("UPDATE permissions SET enabled=1 WHERE code='rbac.users.disable'");
    }
  }
}
