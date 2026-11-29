package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对事务边界、约束翻译和字段映射。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R37DepartmentWriteRollbackHttpTest extends OrganizationManagementHttpFixture {
  /** 故障注入只在专库建短期触发器，保存失败后的数据库必须完整回滚。 */
  @Test
  @DisplayName("TC-R37 部门保存约束失败翻译409且没有部分新增")
  void R37_DatabaseFailureRollsBackDepartmentCreation() {
    String admin = token(1);
    jdbc.execute(
        "CREATE TRIGGER r24_reject_new_department BEFORE INSERT ON departments FOR EACH ROW SIGNAL"
            + " SQLSTATE '23000' SET MYSQL_ERRNO=1062, MESSAGE_TEXT='isolated department constraint"
            + " failure'");
    try {
      ResponseEntity<JsonNode> response =
          call(
              HttpMethod.POST,
              DEPARTMENTS,
              admin,
              Map.of("parentId", 2, "name", "失败项目", "type", "PROJECT"));
      assertEquals(409, response.getStatusCode().value(), String.valueOf(response.getBody()));
      assertEquals("DATA_CONFLICT", response.getBody().path("code").asText());
      assertEquals(
          0,
          jdbc.queryForObject("SELECT COUNT(*) FROM departments WHERE name='失败项目'", Integer.class));
    } finally {
      jdbc.execute("DROP TRIGGER r24_reject_new_department");
    }
  }
}
