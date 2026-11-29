package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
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

/** 核对分页契约和查询边界。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R12RolePaginationHttpTest extends RoleManagementHttpFixture {
  /** 相同筛选控制总数与页面，百分号和下划线视为普通查询文字。 */
  @Test
  @DisplayName("TC-R12 角色分页、AND筛选、大小写搜索和极大越末页")
  void R12_SearchAndPages() throws Exception {
    String admin = token("t09-admin");
    for (String code : List.of("Alpha_1", "alpha%2", "Beta")) create(admin, code, "显示" + code);
    long disabled = jdbc.queryForObject("SELECT id FROM roles WHERE code='Alpha_1'", Long.class);

    success(request("PATCH", role(disabled), admin, Map.of("enabled", false)), 200);
    JsonNode first = success(request("GET", ROLES + "?q=ALPHA&size=1", admin, null), 200);
    JsonNode next = success(request("GET", ROLES + "?q=ALPHA&size=1&page=1", admin, null), 200);
    assertEquals(2, first.get("total").asInt());
    assertEquals(1, next.get("items").size());
    assertTrue(
        first.get("items").get(0).get("id").asLong() < next.get("items").get(0).get("id").asLong());
    assertEquals(
        1,
        success(request("GET", ROLES + "?q=alpha&enabled=false", admin, null), 200)
            .get("total")
            .asInt());
    for (String q : List.of("%25", "_")) {
      assertEquals(
          1, success(request("GET", ROLES + "?q=" + q, admin, null), 200).get("total").asInt());
    }
    assertEquals(
        2,
        success(
                request(
                    "GET",
                    ROLES + "?q=" + "%20".repeat(60) + "AlPhA" + "%20".repeat(60),
                    admin,
                    null),
                200)
            .get("total")
            .asInt());
    JsonNode beyond =
        success(request("GET", ROLES + "?page=2147483647&size=100", admin, null), 200);
    assertEquals(4, beyond.get("total").asInt());
    assertEquals(0, beyond.get("items").size());
    assertEquals(
        0, success(request("GET", ROLES + "?q=absent", admin, null), 200).get("total").asInt());
  }

  /** 计数后提交新角色，已有分页请求仍看到一致快照。 */
  @Test
  @DisplayName("TC-R12 并发创建时角色页和总数保持同一快照")
  void R12_KeepsPageSnapshot() throws Exception {
    String admin = token("t09-admin");
    create(admin, "snapshot-first", "快照角色一");
    PagePause pause = new PagePause(new CountDownLatch(1), new CountDownLatch(1));
    observedCount.pause.set(pause);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<ResponseEntity<String>> read =
          executor.submit(() -> request("GET", ROLES + "?q=snapshot-", admin, null));
      assertTrue(pause.counted().await(10, TimeUnit.SECONDS));
      create(admin, "snapshot-second", "快照角色二");
      pause.resume().countDown();
      JsonNode page = success(read.get(10, TimeUnit.SECONDS), 200);
      assertEquals(1, page.get("total").asInt());
      assertEquals(1, page.get("items").size());
      JsonNode next = success(request("GET", ROLES + "?q=snapshot-", admin, null), 200);
      assertEquals(2, next.get("total").asInt());
      assertEquals(2, next.get("items").size());
    } finally {
      pause.resume().countDown();
      observedCount.pause.set(null);
      executor.shutdownNow();
    }
  }

  /** 格式错误的路径不可写入宽松转换后的目标。 */
  @Test
  @DisplayName("TC-R12 拒绝路径ID和分页整数中的空白及其他进制")
  void R12_RejectsMalformedDecimalParameters() throws Exception {
    String admin = token("t09-admin");
    long target = create(admin, "decimal-target", "原角色");
    String malformedRole = ROLES + "/0%20" + target;
    assertError(
        request("PATCH", malformedRole, admin, Map.of("name", "错误目标")), 400, "INVALID_ARGUMENT");
    assertError(
        request("GET", malformedRole + "/permissions", admin, null), 400, "INVALID_ARGUMENT");
    assertError(
        request("PUT", malformedRole + "/permissions", admin, Map.of("ids", List.of())),
        400,
        "INVALID_ARGUMENT");
    for (String query : List.of("page=0%201", "size=1%202", "page=0x0")) {
      assertError(request("GET", ROLES + "?" + query, admin, null), 400, "INVALID_ARGUMENT");
    }
    assertEquals(
        "原角色", jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, target));
  }
}
