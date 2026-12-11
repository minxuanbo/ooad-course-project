package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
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
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R16RoleMaintenanceProtectionTest extends RoleManagementHttpFixture {
  /** 修改自己最后一组维护授权时必须回滚整个角色变更，包括名称。 */
  @Test
  @DisplayName("TC-R16 最后完整管理员的角色状态和权限受同一保护")
  void R16_ProtectsLastAdministrator() throws Exception {
    String admin = token("t09-admin");
    assertError(
        request("PATCH", role(adminRoleId), admin, Map.of("enabled", false, "name", "不得保存")),
        409,
        "LAST_ADMIN_REQUIRED");
    assertEquals(
        "t09-admin",
        jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, adminRoleId));
    List<Long> original = savedIds(adminRoleId);
    List<Long> partial =
        original.stream()
            .filter(id -> !id.equals(permissionIds.get("rbac.roles.permissions.write")))
            .toList();
    assertError(
        request("PUT", selected(adminRoleId), admin, Map.of("ids", partial)),
        409,
        "LAST_ADMIN_REQUIRED");
    assertEquals(original, savedIds(adminRoleId));

    success(request("PATCH", role(adminRoleId), admin, Map.of("name", "普通名字不影响授权")), 200);
    assertEquals(200, request("GET", ROLES, admin, null).getStatusCode().value());
  }

  /** 一个用户多个角色可汇总K，而不同用户的零散能力不能拼成维护者。 */
  @Test
  @DisplayName("TC-R16 最后管理员逐用户计算完整K并支持本人多角色汇总")
  void R16_CountsCompleteUsersRatherThanRoles() throws Exception {
    long critical = permissionIds.get("rbac.roles.permissions.write");
    List<Long> partial = permissionIds.values().stream().filter(id -> id != critical).toList();
    account("t09-partial", rootId, partial);
    account("t09-fragment", rootId, List.of(critical));
    String admin = token("t09-admin");
    assertError(
        request("PATCH", role(adminRoleId), admin, Map.of("enabled", false)),
        409,
        "LAST_ADMIN_REQUIRED");
    long split =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  RoleEntity original = roles.findById(adminRoleId).orElseThrow();
                  PermissionEntity permission = permissions.findById(critical).orElseThrow();
                  original.revokePermission(permission);
                  RoleEntity second = roles.save(new RoleEntity("t09-split", "同一人另一角色"));
                  second.grantPermission(permission);
                  Long userId =
                      jdbc.queryForObject(
                          "SELECT id FROM users WHERE username='t09-admin'", Long.class);
                  users.findById(userId).orElseThrow().assignRole(second);
                  return second.getId();
                });

    success(request("PATCH", role(adminRoleId), admin, Map.of("name", "多角色完整维护者")), 200);
    assertError(
        request("PUT", selected(split), admin, Map.of("ids", List.of())),
        409,
        "LAST_ADMIN_REQUIRED");
    assertEquals(List.of(critical), savedIds(split));
  }

  /** 角色定义和选权两个入口共同串行化，不能各自把另一人当作保底管理员。 */
  @Test
  @DisplayName("TC-R16 两名管理员同时停用角色及撤空权限只能成功一次")
  void R16_SerializesRoleWriters() throws Exception {
    long other = account("t09-other-admin", rootId, new ArrayList<>(permissionIds.values()));
    String first = token("t09-admin");
    String second = token("t09-other-admin");
    List<Integer> statuses =
        concurrently(
            () -> request("PATCH", role(adminRoleId), first, Map.of("enabled", false)),
            () -> request("PUT", selected(other), second, Map.of("ids", List.of())));
    assertEquals(List.of(200, 409), statuses);
    assertEquals(1, completeAdministrators());
    assertEquals(permissionIds.size(), savedIds(adminRoleId).size());
    assertTrue(savedIds(other).isEmpty() || savedIds(other).size() == permissionIds.size());
  }

  /** 资源映射和角色变更跨票共用根锁，保护是同一事务规则。 */
  @Test
  @DisplayName("TC-R16 与T07同时撤销不同维护者关键能力仍保留完整K")
  void R16_SerializesWithResourceChanges() throws Exception {
    long privateRead = alternativePermission("t09-private-users-read", "rbac.users.read");
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              RoleEntity admin = roles.findById(adminRoleId).orElseThrow();
              admin.revokePermission(
                  permissions.findById(permissionIds.get("rbac.users.read")).orElseThrow());
              admin.grantPermission(permissions.findById(privateRead).orElseThrow());
            });
    long other = account("t09-cross-admin", rootId, new ArrayList<>(permissionIds.values()));
    String first = token("t09-admin");
    String second = token("t09-cross-admin");
    assertEquals(
        List.of(200, 409),
        concurrently(
            () ->
                request("PATCH", PERMISSIONS + "/" + privateRead, first, Map.of("enabled", false)),
            () -> request("PATCH", role(other), second, Map.of("enabled", false))));
    assertEquals(1, completeAdministrators());
  }

  /** 等锁时拥有的权限在事务执行前已被撤回，则原请求不能继续保存。 */
  @Test
  @DisplayName("TC-R16 等待共同根锁后重新检查授权并拒绝过期请求")
  void R16_RechecksAfterWaiting() throws Exception {
    long writer = account("t09-waiting", rootId, List.of(permissionIds.get("rbac.roles.write")));
    String token = token("t09-waiting");
    CountDownLatch entered = new CountDownLatch(1);
    observedLock.entered.set(entered);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    AtomicReference<Future<ResponseEntity<String>>> waiting = new AtomicReference<>();
    try {
      new TransactionTemplate(transactions)
          .executeWithoutResult(
              status -> {
                departments.lockById(rootId).orElseThrow();
                waiting.set(
                    executor.submit(
                        () -> request("PATCH", role(adminRoleId), token, Map.of("name", "过期写入"))));
                try {
                  assertTrue(entered.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                  Thread.currentThread().interrupt();
                  throw new IllegalStateException(exception);
                }
                jdbc.update("DELETE FROM role_permissions WHERE role_id=?", writer);
                fixtureData().rolePermissions(writer);
              });
      assertError(waiting.get().get(20, TimeUnit.SECONDS), 403, "MANAGEMENT_ACCESS_DENIED");
      assertEquals(
          "t09-admin",
          jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, adminRoleId));
    } finally {
      observedLock.entered.set(null);
      executor.shutdownNow();
    }
  }
}
