package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对多个主体共享角色及角色授权关系。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R13SharedRoleHttpTest extends RoleManagementHttpFixture {
  /** 角色可跨已登记应用选权，权限与API映射仍须同系统。 */
  @Test
  @DisplayName("TC-R13 共享角色可以维护多个登记应用的权限")
  void R13_RegisteredApplicationAssignments() throws Exception {
    long foreign =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  ApplicationSystemEntity system =
                      systems.save(new ApplicationSystemEntity("other", "已登记应用"));
                  return permissions
                      .save(new PermissionEntity(system, "other.read", "应用权限", PermissionType.MENU))
                      .getId();
                });
    String admin = token("t09-admin");
    long local = account("t09-local", rootId, List.of(permissionIds.get("rbac.users.read")));
    success(request("PUT", selected(local), admin, Map.of("ids", List.of(foreign))), 200);
    assertEquals(List.of(foreign), savedIds(local));
    long mixed =
        account("t09-mixed", rootId, List.of(foreign, permissionIds.get("rbac.users.read")));
    success(request("PUT", selected(mixed), admin, Map.of("ids", List.of())), 200);
    assertTrue(savedIds(mixed).isEmpty());
  }

  /** 登录令牌不携带授权快照，保存和清空立即改变下一次真实请求。 */
  @Test
  @DisplayName("TC-R13 授权撤销立即影响HTTP与再次登录，多角色共享权限")
  void R13_ChangesActualAuthorization() throws Exception {
    String admin = token("t09-admin");
    long target = account("t09-employee", childId, List.of());
    assertError(login("t09-employee"), 403, "MANAGEMENT_ACCESS_DENIED");
    long userRead = permissionIds.get("rbac.users.read");

    success(
        request(
            "PUT",
            selected(target),
            admin,
            Map.of("ids", List.of(userRead, permissionIds.get("rbac.login")))),
        200);
    String employee = token("t09-employee");
    assertEquals(200, request("GET", USERS, employee, null).getStatusCode().value());
    assertError(request("GET", LOGS, employee, null), 403, "PERMISSION_DENIED");

    success(
        request(
            "PUT",
            selected(target),
            admin,
            Map.of(
                "ids",
                List.of(
                    userRead,
                    permissionIds.get("rbac.logs.read"),
                    permissionIds.get("rbac.login")))),
        200);
    assertError(request("GET", LOGS, employee, null), 403, "MANAGEMENT_SCOPE_DENIED");

    success(request("PUT", selected(target), admin, Map.of("ids", List.of())), 200);
    assertError(request("GET", USERS, employee, null), 403, "MANAGEMENT_ACCESS_DENIED");
    assertError(login("t09-employee"), 403, "MANAGEMENT_ACCESS_DENIED");
    assertEquals(200, request("GET", USERS, admin, null).getStatusCode().value());

    success(
        request(
            "PUT",
            selected(target),
            admin,
            Map.of("ids", List.of(permissionIds.get("rbac.workspace")))),
        200);
    assertError(login("t09-employee"), 403, "MANAGEMENT_ACCESS_DENIED");
  }
}
