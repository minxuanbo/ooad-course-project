package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.hibernate.SessionFactory;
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
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R12AssignableRolesPaginationHttpTest extends PersonnelManagementHttpFixture {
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
}
