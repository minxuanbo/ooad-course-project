package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 核对可读范围与写权限的独立判断。 */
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
class R11PersonnelWriteFlagsHttpTest extends PersonnelManagementHttpFixture {
  /** 可见人员的写入标记仍来自目标范围和管理级别，写接口重新校验。 */
  @Test
  @DisplayName("TC-R11 范围外人员可见但不可写，范围内仍保护本人")
  void R11_DirectorySeparatesReadingAndWriting() throws Exception {
    String manager = token(DEPT);
    JsonNode outside =
        success(request("GET", USERS + "?departmentId=" + siblingId, manager, null), 200)
            .path("items")
            .get(0);
    assertEquals(siblingUserId, outside.path("id").asLong());
    assertFalse(outside.path("writable").asBoolean());
    assertError(
        request("PUT", userRoles(siblingUserId), manager, Map.of("ids", List.of(personnelRoleId))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertTrue(savedRoleIds(siblingUserId).isEmpty());
    JsonNode inside =
        success(request("GET", USERS + "?departmentId=" + childId, manager, null), 200)
            .path("items");
    Map<Long, Boolean> writable = new HashMap<>();
    inside.forEach(user -> writable.put(user.path("id").asLong(), user.path("writable").asBoolean()));
    assertEquals(Boolean.FALSE, writable.get(deptUserId));
    assertEquals(Boolean.TRUE, writable.get(employeeUserId));
  }
}
