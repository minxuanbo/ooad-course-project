package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 验证资源变更的最后维护者保护和锁内重新鉴权。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R16ResourceContractTest extends ResourceContractFixture {
  /** 保护逐人完整K，不能把只读人员及零散授权拼成完整维护者。 */
  @Test
  @DisplayName("TC-R16 最后一名完整维护者的权限API及映射均不可破坏")
  void R16_ProtectsCompleteMaintenanceCapabilities() throws Exception {
    String token = token("t07-admin");
    long target = permissionIds.get("rbac.resources.read");
    long api = apiIds.get(new RbacCatalog.Route("GET", SYSTEMS));
    assertError(
        request("PATCH", PERMISSIONS + "/" + target, token, Map.of("enabled", false)),
        409,
        "LAST_ADMIN_REQUIRED");
    assertError(
        request("PATCH", APIS + "/" + api, token, Map.of("enabled", false)),
        409,
        "LAST_ADMIN_REQUIRED");
    assertError(
        request("PUT", mapping(target), token, Map.of("ids", List.of())),
        409,
        "LAST_ADMIN_REQUIRED");
    assertEquals(1, savedApiIds(target).size());
    assertEquals(
        true,
        jdbc.queryForObject("SELECT enabled FROM permissions WHERE id=?", Boolean.class, target));
    assertEquals(
        true,
        jdbc.queryForObject("SELECT enabled FROM api_resources WHERE id=?", Boolean.class, api));
    data(
        request(
            "PATCH",
            PERMISSIONS + "/" + permissionIds.get("rbac.workspace"),
            token,
            Map.of("enabled", false)));
    assertEquals(200, request("GET", SYSTEMS, token, null).getStatusCode().value());
  }

  /** 两名维护者同时失去各自关键能力时，共同根锁只允许一次不会清零的提交。 */
  @Test
  @DisplayName("TC-R16 实际并发HTTP写入不能同时撤空两名完整维护者")
  void R16_SerializesConcurrentAdminChanges() throws Exception {
    Map<String, Long> backup = new HashMap<>();
    for (Map.Entry<String, List<RbacCatalog.Route>> entry : RbacCatalog.definitions().entrySet()) {
      backup.put(
          entry.getKey(),
          extraPermission(
              "t07-backup-" + entry.getKey(),
              PermissionType.BUTTON,
              entry.getValue().stream().map(apiIds::get).toList()));
    }
    account("t07-backup", rootId, new ArrayList<>(backup.values()));
    String first = token("t07-admin");
    String second = token("t07-backup");
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Future<Integer> a =
          executor.submit(
              () -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return request(
                        "PATCH",
                        PERMISSIONS + "/" + permissionIds.get("rbac.resources.read"),
                        first,
                        Map.of("enabled", false))
                    .getStatusCode()
                    .value();
              });
      Future<Integer> c =
          executor.submit(
              () -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return request(
                        "PATCH",
                        PERMISSIONS + "/" + backup.get("rbac.resources.read"),
                        second,
                        Map.of("enabled", false))
                    .getStatusCode()
                    .value();
              });
      assertTrue(ready.await(5, TimeUnit.SECONDS));
      start.countDown();
      List<Integer> statuses =
          new ArrayList<>(List.of(a.get(15, TimeUnit.SECONDS), c.get(15, TimeUnit.SECONDS)));
      Collections.sort(statuses);
      assertEquals(List.of(200, 409), statuses);
      long complete =
          jdbc
              .queryForList(
                  "SELECT id FROM users WHERE enabled=1 AND department_id=?", Long.class, rootId)
              .stream()
              .filter(
                  id ->
                      effective.canEnter(id)
                          && effective.routes(id).containsAll(RbacCatalog.maintenanceRoutes()))
              .count();
      assertEquals(1, complete);
    } finally {
      start.countDown();
      executor.shutdownNow();
    }
  }

  /** 请求通过AOP后被根锁阻塞，等待期间撤权，拿锁后必须重新读取并拒绝。 */
  @Test
  @DisplayName("TC-R16 等待共同根锁期间已撤销的授权不能继续写入")
  void R16_RechecksPermissionAfterWaitingForLock() throws Exception {
    List<Long> routes =
        RbacCatalog.definitions().get("rbac.resources.write").stream().map(apiIds::get).toList();
    long privateWrite = extraPermission("t07-waiting-write", PermissionType.BUTTON, routes);
    account("t07-waiting", rootId, List.of(privateWrite));
    String token = token("t07-waiting");
    CountDownLatch entered = new CountDownLatch(1);
    observeRootLock(entered);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    AtomicReference<Future<ResponseEntity<String>>> waiting = new AtomicReference<>();
    try {
      new TransactionTemplate(transactions)
          .executeWithoutResult(
              status -> {
                departments.lockById(rootId).orElseThrow();
                waiting.set(
                    executor.submit(
                        () ->
                            request(
                                "PATCH",
                                PERMISSIONS + "/" + permissionIds.get("rbac.logs.read"),
                                token,
                                Map.of("enabled", false))));
                try {
                  assertTrue(entered.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                  Thread.currentThread().interrupt();
                  throw new IllegalStateException(exception);
                }
                long[] affectedRoles = jdbc.queryForList(
                    "SELECT role_id FROM role_permissions WHERE permission_id=?", Long.class, privateWrite)
                    .stream().mapToLong(Long::longValue).toArray();
                jdbc.update("DELETE FROM role_permissions WHERE permission_id=?", privateWrite);
                fixtureData().rolePermissions(affectedRoles);
              });
      assertError(waiting.get().get(15, TimeUnit.SECONDS), 403, "PERMISSION_DENIED");
      assertEquals(
          true,
          jdbc.queryForObject(
              "SELECT enabled FROM permissions WHERE id=?",
              Boolean.class,
              permissionIds.get("rbac.logs.read")));
    } finally {
      observeRootLock(null);
      executor.shutdownNow();
    }
  }
}
