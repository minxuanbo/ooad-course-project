package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 真实 MySQL 写入失败时，角色继承关系和 HTTP 错误码必须保持一致。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R27RoleParentTransactionHttpTest extends RoleManagementHttpFixture {
  private static final String PARENTS = ROLES + "/%d/parents";

  /** 先持久化一条父边，失败替换后查询实际数据库，确认旧边未被删除。 */
  @Test
  @DisplayName("TC-R27 继承关系保存冲突及存储故障分别返回 409 和 500，均保留原父角色")
  void R27_FailedParentReplacementKeepsOldEdge() throws Exception {
    String admin = token("t09-admin");
    long child = create(admin, "child", "子角色");
    long original = create(admin, "original", "原父角色");
    long replacement = create(admin, "replacement", "新父角色");
    String path = PARENTS.formatted(child);
    success(request("PUT", path, admin, Map.of("ids", List.of(original))), 200);
    for (String state : List.of("23000", "45000")) {
      boolean conflict = state.equals("23000");
      jdbc.execute(
          "CREATE TRIGGER r41_fail_parent BEFORE INSERT ON role_inheritance FOR EACH ROW"
              + " SIGNAL SQLSTATE '"
              + state
              + "' SET MYSQL_ERRNO="
              + (conflict ? 1062 : 1644)
              + ", MESSAGE_TEXT='R27 deliberate storage failure'");
      try {
        assertError(
            request("PUT", path, admin, Map.of("ids", List.of(replacement))),
            conflict ? 409 : 500,
            conflict ? "DATA_CONFLICT" : "INTERNAL_ERROR");
        assertEquals(List.of(original), savedParents(child));
      } finally {
        jdbc.execute("DROP TRIGGER r41_fail_parent");
      }
    }
    success(request("PUT", path, admin, Map.of("ids", List.of(replacement))), 200);
    assertEquals(List.of(replacement), savedParents(child));
  }

  /** 独立读取已提交的直接父关系，避免从权限投影反推配置。 */
  private List<Long> savedParents(long child) {
    return jdbc.queryForList(
        "SELECT parent_role_id FROM role_inheritance WHERE role_id=?", Long.class, child);
  }
}
