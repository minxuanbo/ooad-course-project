package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture.PagePause;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture.RoleCountObservation;
import java.util.*;
import java.util.concurrent.*;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对分页契约和查询边界。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import({PersonnelManagementHttpFixture.LockFixtures.class, RoleCountObservation.class})
class R12AssignableRolesPaginationHttpTest extends PersonnelManagementHttpFixture {
  @Autowired
  private RoleCountObservation observedCount;

  /** 页大小约束实际角色实体读取量，不能读取全部候选后在内存裁剪。 */
  @Test
  @DisplayName("TC-R12 候选过滤计数分页在数据库完成且避免逐角色查询")
  void R12_LoadsOnlyRequestedCandidatePage() throws Exception {
    for (int index = 0; index < 50; index++) role("t11-empty-" + index, List.of(), true);
    String dept = token(DEPT);
    SessionFactory factory = entityManagerFactory.unwrap(SessionFactory.class);
    factory.getStatistics().clear();
    JsonNode page =
        success(request("GET", assignable(employeeUserId) + "?size=2", dept, null), 200);
    assertEquals(51, page.get("total").asLong());
    assertEquals(2, page.get("items").size());
    long loaded =
        factory.getStatistics().getEntityStatistics(RoleEntity.class.getName()).getLoadCount();
    assertTrue(loaded <= 8, "角色实体实际加载数=" + loaded);
  }

  /** 计数结束后通过另一 HTTP 请求启用候选，当前读页仍使用计数时的快照。 */
  @Test
  @DisplayName("TC-R12 并发启用候选时条目与总数保持同一快照")
  void R12_AssignablePageKeepsCountSnapshot() throws Exception {
    long initial = role("t11-snapshot-existing", List.of(), true);
    long enabledLater = role("t11-snapshot-enabled-later", List.of(), false);
    String reader = token(DEPT);
    String writer = token(ROOT);
    String path = assignable(employeeUserId) + "?q=t11-snapshot-&size=2";
    PagePause pause = new PagePause(new CountDownLatch(1), new CountDownLatch(1));
    observedCount.pause.set(pause);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<ResponseEntity<String>> inFlight =
          executor.submit(() -> request("GET", path, reader, null));
      assertTrue(pause.counted().await(10, TimeUnit.SECONDS), "候选计数应先完成");
      success(request("PATCH", ROLES + "/" + enabledLater, writer, Map.of("enabled", true)), 200);
      pause.resume().countDown();

      JsonNode page = success(inFlight.get(10, TimeUnit.SECONDS), 200);
      assertEquals(1, page.path("total").asInt());
      assertEquals(1, page.path("items").size());
      assertEquals(initial, page.path("items").get(0).path("id").asLong());

      JsonNode next = success(request("GET", path, reader, null), 200);
      assertEquals(2, next.path("total").asInt());
      assertEquals(2, next.path("items").size());
      assertEquals(initial, next.path("items").get(0).path("id").asLong());
      assertEquals(enabledLater, next.path("items").get(1).path("id").asLong());
    } finally {
      pause.resume().countDown();
      observedCount.pause.set(null);
      executor.shutdownNow();
    }
  }
}
