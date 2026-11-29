package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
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
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R37PersonnelWriteAndMappingHttpTest extends PersonnelManagementHttpFixture {
  /** 两种保存故障分别核对稳定错误码及已提交数据不被部分覆盖。 */
  @Test
  @DisplayName("TC-R37 数据库保存故障回滚角色及调动并返回稳定错误")
  void R37_RollsBackStorageFailures() throws Exception {
    String root = token(ROOT);
    long previousRole = role("t11-previous", List.of(permissionIds.get("rbac.users.read")), true);

    success(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(previousRole))), 200);
    jdbc.execute(
        "CREATE TRIGGER t11_fail_roles BEFORE INSERT ON user_roles FOR EACH ROW BEGIN IF"
            + " NEW.user_id="
            + employeeUserId
            + " AND NEW.role_id="
            + personnelRoleId
            + " THEN SIGNAL SQLSTATE '23000' SET MYSQL_ERRNO=1062,MESSAGE_TEXT='T11 forced"
            + " conflict'; END IF; END");
    try {
      assertError(
          request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(personnelRoleId))),
          409,
          "DATA_CONFLICT");
      assertEquals(List.of(previousRole), savedRoleIds(employeeUserId));
    } finally {
      jdbc.execute("DROP TRIGGER t11_fail_roles");
    }
    jdbc.execute(
        "CREATE TRIGGER t11_fail_move BEFORE UPDATE ON users FOR EACH ROW BEGIN IF NEW.id="
            + employeeUserId
            + " AND NEW.department_id="
            + childId
            + " THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='T11 forced storage failure'; END IF;"
            + " END");
    try {
      assertError(
          request("PUT", department(employeeUserId), root, Map.of("departmentId", childId)),
          500,
          "INTERNAL_ERROR");
      assertEquals(
          grandchildId,
          jdbc.queryForObject(
              "SELECT department_id FROM users WHERE id=?", Long.class, employeeUserId));
      assertEquals(List.of(previousRole), savedRoleIds(employeeUserId));
    } finally {
      jdbc.execute("DROP TRIGGER t11_fail_move");
    }

    success(request("PUT", department(employeeUserId), root, Map.of("departmentId", childId)), 200);
  }

  /** 人员列表的姓名和岗位使用不同于工号的夹具值，逐项验证跨层映射。 */
  @Test
  @DisplayName("TC-R37 人员列表保留数据库姓名工号岗位与部门真值")
  void R37_PersonFieldsSurviveMappings() throws Exception {
    jdbc.update(
        "UPDATE users SET name=?,position=? WHERE id=?", "映射核对人员", "映射核对岗位", employeeUserId);
    String username =
        jdbc.queryForObject("SELECT username FROM users WHERE id=?", String.class, employeeUserId);
    JsonNode page = success(request("GET", USERS + "?q=" + username, token(ROOT), null), 200);
    assertEquals(1, page.get("total").asInt());
    assertEquals(1, page.get("items").size());
    JsonNode person = page.get("items").get(0);
    assertStoredUser(person, employeeUserId);
    assertEquals(
        jdbc.queryForObject("SELECT position FROM users WHERE id=?", String.class, employeeUserId),
        person.get("position").asText());
    assertEquals(
        jdbc.queryForObject("SELECT name FROM departments WHERE id=?", String.class, grandchildId),
        person.get("departmentName").asText());
  }
}
