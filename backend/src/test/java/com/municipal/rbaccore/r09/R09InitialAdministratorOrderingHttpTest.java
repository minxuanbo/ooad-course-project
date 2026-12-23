package com.municipal.rbaccore.r09;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 核对初始化来源管理员置顶及数据库分页。 */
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
class R09InitialAdministratorOrderingHttpTest extends ManagementHttpFixture {
  /** 暂时移除初始化标识，核对管理员账号与其他人员按同一顺序分页。 */
  @Test
  @DisplayName("TC-R09 无初始化来源时人员列表按编号排序")
  void R09_WithoutBootstrapSource() throws Exception {
    long sourceId =
        jdbc.queryForObject("SELECT id FROM import_sources WHERE source_type='BOOTSTRAP'", Long.class);
    String admin = token("admin", ADMIN_PASSWORD);
    try {
      jdbc.update("UPDATE import_sources SET source_type='EMPLOYEE' WHERE id=?", sourceId);
      JsonNode page = body(request("GET", USERS + "?size=2", admin, null)).path("data");
      assertEquals(2, page.path("items").size());
      assertEquals(
          jdbc.queryForList("SELECT id FROM users ORDER BY id LIMIT 2", Long.class),
          List.of(
              page.path("items").get(0).path("id").asLong(),
              page.path("items").get(1).path("id").asLong()));
    } finally {
      jdbc.update("UPDATE import_sources SET source_type='BOOTSTRAP' WHERE id=?", sourceId);
    }
  }

  /** 初始化来源管理员置顶且兼容自定义工号，筛选排除时不插回，翻页不重复。 */
  @Test
  @DisplayName("TC-R09 初始化管理员按来源置顶且筛选排除不插回")
  void R09_InitialAdminOrdering() throws Exception {
    long adminId =
        jdbc.queryForObject(
            "SELECT user_id FROM import_sources WHERE source_type='BOOTSTRAP'", Long.class);
    String originalUsername =
        jdbc.queryForObject("SELECT username FROM users WHERE id=?", String.class, adminId);
    try {
      // 模拟初始化时配置了其他管理员工号，置顶顺序仍按导入来源判断。
      fixtureData().username(adminId, "ceo-custom-100001");
      String admin = token("ceo-custom-100001", ADMIN_PASSWORD);
      JsonNode first = body(request("GET", USERS + "?size=1", admin, null)).get("data");
      assertEquals(adminId, first.get("items").get(0).get("id").asLong());
      assertEquals("ceo-custom-100001", first.get("items").get(0).get("username").asText());
      java.util.Set<Long> seen = new java.util.LinkedHashSet<>();
      for (int page = 0; page < 5; page++) {
        JsonNode slice =
            body(request("GET", USERS + "?size=100&page=" + page, admin, null)).get("data");
        slice.get("items").forEach(item -> assertTrue(seen.add(item.get("id").asLong())));
      }
      assertTrue(seen.contains(adminId));
      // 选择不含管理员的部门直属筛选，管理员不得插回，其余按id升序。
      long otherDepartment =
          jdbc.queryForObject(
              "SELECT d.id FROM departments d WHERE d.id<>(SELECT department_id FROM users WHERE"
                  + " id=?) AND EXISTS(SELECT 1 FROM users u WHERE u.department_id=d.id)"
                  + " ORDER BY d.id LIMIT 1",
              Long.class,
              adminId);
      JsonNode filtered =
          body(request(
                  "GET",
                  USERS + "?departmentId=" + otherDepartment + "&departmentScope=DIRECT&size=100",
                  admin,
                  null))
              .get("data");
      long previous = 0;
      for (JsonNode item : filtered.get("items")) {
        long id = item.get("id").asLong();
        assertNotEquals(adminId, id);
        assertTrue(id > previous);
        previous = id;
      }
    } finally {
      fixtureData().username(adminId, originalUsername);
    }
  }
}
