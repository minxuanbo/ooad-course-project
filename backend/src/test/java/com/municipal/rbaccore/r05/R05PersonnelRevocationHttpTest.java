package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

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

/** 核对有效授权链及当前账号状态对受控操作的影响。 */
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
class R05PersonnelRevocationHttpTest extends PersonnelManagementHttpFixture {
  /** 撤权后旧令牌失去具体操作权限，再次管理登录按T04口径拒绝。 */
  @Test
  @DisplayName("TC-R05 撤权即时影响后续请求与再次登录")
  void R05_RevocationAffectsRequestsAndLogin() throws Exception {
    String root = token(ROOT);

    success(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(personnelRoleId))),
        200);
    String employee = token(EMPLOYEE);

    success(request("GET", USERS, employee, null), 200);

    success(request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of())), 200);
    assertError(request("GET", USERS, employee, null), 403, "MANAGEMENT_ACCESS_DENIED");
    assertError(login(EMPLOYEE), 403, "MANAGEMENT_ACCESS_DENIED");
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
    assertTrue(
        jdbc.queryForObject("SELECT enabled FROM users WHERE id=?", Boolean.class, employeeUserId));
  }
}
