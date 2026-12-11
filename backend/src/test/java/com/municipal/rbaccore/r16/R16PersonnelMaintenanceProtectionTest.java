package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对并发修改和最后维护者保护。 */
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
class R16PersonnelMaintenanceProtectionTest extends PersonnelManagementHttpFixture {
  /** 最后一名完整K管理者不能被撤权、停用或移出共同根。 */
  @Test
  @DisplayName("TC-R16 最后管理员保护覆盖撤权、停用与移出根")
  void R16_ProtectsLastAdministrator() throws Exception {
    jdbc.update("DELETE FROM user_roles WHERE user_id=?", root2UserId);
    fixtureData().userRoles(root2UserId);
    String root = token(ROOT);
    assertEquals(1, completeAdministrators());
    assertError(
        request("PUT", userRoles(rootUserId), root, Map.of("ids", List.of())),
        409,
        "LAST_ADMIN_REQUIRED");
    assertError(
        request("PATCH", status(rootUserId), root, Map.of("enabled", false)),
        409,
        "LAST_ADMIN_REQUIRED");
    assertError(
        request("PUT", department(rootUserId), root, Map.of("departmentId", childId)),
        409,
        "LAST_ADMIN_REQUIRED");
    assertEquals(1, completeAdministrators());
    assertEquals(List.of(fullRoleId), savedRoleIds(rootUserId));
    assertTrue(
        jdbc.queryForObject("SELECT enabled FROM users WHERE id=?", Boolean.class, rootUserId));

    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", root2UserId, fullRoleId);
    fixtureData().userRoles(root2UserId);
    assertEquals(2, completeAdministrators());

    success(request("PUT", userRoles(rootUserId), root, Map.of("ids", List.of())), 200);
    assertEquals(1, completeAdministrators());
  }

  /** 两名完整管理者并发撤权时只允许一个提交，不能把完整K清零。 */
  @Test
  @DisplayName("TC-R16 并发撤权至少保留一名完整管理员")
  void R16_ConcurrentRevocationsKeepOneAdministrator() throws Exception {
    String first = token(ROOT);
    String second = token(ROOT2);
    assertEquals(2, completeAdministrators());
    List<Integer> statuses =
        concurrently(
            () -> request("PUT", userRoles(root2UserId), first, Map.of("ids", List.of())),
            () -> request("PUT", userRoles(rootUserId), second, Map.of("ids", List.of())));
    assertEquals(1, statuses.stream().filter(status -> status == 200).count(), statuses::toString);
    assertEquals(1, statuses.stream().filter(status -> status != 200).count(), statuses::toString);
    assertEquals(1, completeAdministrators());
  }

  /** 跨角色维护与人员停用入口也必须按同一个根锁保护同一完整K计数。 */
  @Test
  @DisplayName("TC-R16 与T09并发变更不能同时清空两名完整维护者")
  void R16_SharesProtectionWithRoleMaintenance() throws Exception {
    long backup = role("t11-backup", new ArrayList<>(permissionIds.values()), true);
    jdbc.update("DELETE FROM user_roles WHERE user_id=?", root2UserId);
    fixtureData().userRoles(root2UserId);
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", root2UserId, backup);
    fixtureData().userRoles(root2UserId);
    long partial =
        role(
            "t11-partial-operator",
            List.of(permissionIds.get("rbac.roles.write"), permissionIds.get("rbac.users.disable")),
            true);
    account("t11-partial-operator", rootId, List.of(partial));
    String operator = token("t11-partial-operator");
    List<Integer> statuses =
        concurrently(
            () -> request("PATCH", ROLES + "/" + backup, operator, Map.of("enabled", false)),
            () -> request("PATCH", status(rootUserId), operator, Map.of("enabled", false)));
    assertEquals(List.of(200, 409), statuses);
    assertEquals(1, completeAdministrators());
  }

  /** 目标在请求等待共同根锁期间调出范围，写事务拿锁后必须读取新归属。 */
  @Test
  @DisplayName("TC-R16 锁等待期间目标调出范围后拒绝旧请求")
  void R16_RechecksTargetScopeAfterLockWait() throws Exception {
    String dept = token(DEPT);
    CountDownLatch entered = new CountDownLatch(1);
    observedLock.entered.set(entered);
    AtomicReference<Future<ResponseEntity<String>>> future = new AtomicReference<>();
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      new TransactionTemplate(transactions)
          .executeWithoutResult(
              transaction -> {
                departments.lockById(rootId).orElseThrow();
                future.set(
                    executor.submit(
                        () ->
                            request(
                                "PATCH", status(employeeUserId), dept, Map.of("enabled", false))));
                try {
                  assertTrue(entered.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                  Thread.currentThread().interrupt();
                  throw new IllegalStateException(exception);
                }
                jdbc.update(
                    "UPDATE users SET department_id=? WHERE id=?", siblingId, employeeUserId);
                fixtureData().person(employeeUserId);
              });
      assertError(future.get().get(15, TimeUnit.SECONDS), 403, "MANAGEMENT_SCOPE_DENIED");
      assertTrue(
          jdbc.queryForObject(
              "SELECT enabled FROM users WHERE id=?", Boolean.class, employeeUserId));
      assertEquals(
          siblingId,
          jdbc.queryForObject(
              "SELECT department_id FROM users WHERE id=?", Long.class, employeeUserId));
    } finally {
      observedLock.entered.set(null);
      executor.shutdownNow();
    }
  }
}
