package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对事务边界、约束翻译和字段映射。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R37RoleWriteTransactionHttpTest extends RoleManagementHttpFixture {
  /** 非约束故障也必须整体回滚，SQL或驱动消息不得出现在响应中。 */
  @Test
  @DisplayName("TC-R37 关联写入约束冲突409、存储故障500均原子回滚")
  void R37_RollsBackStorageFailures() throws Exception {
    String admin = token("t09-admin");
    long oldPermission = permissionIds.get("rbac.users.read");
    long nextPermission = permissionIds.get("rbac.logs.read");
    long target = account("t09-rollback", rootId, List.of(oldPermission));
    for (String state : List.of("23000", "45000")) {
      int errno = state.equals("23000") ? 1062 : 1644;
      jdbc.execute(
          "CREATE TRIGGER t09_fail_permission BEFORE INSERT ON role_permissions FOR EACH ROW BEGIN"
              + " IF NEW.role_id="
              + target
              + " AND NEW.permission_id="
              + nextPermission
              + " THEN SIGNAL SQLSTATE '"
              + state
              + "' SET MYSQL_ERRNO="
              + errno
              + ",MESSAGE_TEXT='T09 deliberate storage failure'; END IF; END");
      try {
        assertError(
            request("PUT", selected(target), admin, Map.of("ids", List.of(nextPermission))),
            state.equals("23000") ? 409 : 500,
            state.equals("23000") ? "DATA_CONFLICT" : "INTERNAL_ERROR");
        assertEquals(
            List.of(oldPermission, permissionIds.get("rbac.login")).stream().sorted().toList(),
            savedIds(target));
      } finally {
        jdbc.execute("DROP TRIGGER t09_fail_permission");
      }
    }
    jdbc.execute(
        "CREATE TRIGGER t09_fail_role BEFORE UPDATE ON roles FOR EACH ROW BEGIN IF NEW.id="
            + target
            + " THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='T09 rejected definition'; END IF;"
            + " END");
    try {
      assertError(
          request("PATCH", role(target), admin, Map.of("name", "不得保存", "enabled", false)),
          500,
          "INTERNAL_ERROR");
      assertEquals(
          "t09-rollback",
          jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, target));
      assertTrue(
          jdbc.queryForObject("SELECT enabled FROM roles WHERE id=?", Boolean.class, target));
    } finally {
      jdbc.execute("DROP TRIGGER t09_fail_role");
    }

    success(request("PUT", selected(target), admin, Map.of("ids", List.of(nextPermission))), 200);
    assertEquals(List.of(nextPermission), savedIds(target));
  }
}
