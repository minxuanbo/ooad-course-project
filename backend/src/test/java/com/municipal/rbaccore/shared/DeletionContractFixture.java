package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import java.util.function.LongFunction;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 四种实现共用真实删除请求和独立权限门禁，不在各套中复制相同的数据库场景。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
public abstract class DeletionContractFixture extends ApplicationManagementContractFixture {
  /** 成功删除无响应正文，不能被管理端统一信封包装为普通查询结果。 */
  protected void deleted(String path, String admin) {
    ResponseEntity<JsonNode> response = call(HttpMethod.DELETE, path, admin, null);
    assertEquals(204, response.getStatusCode().value(), String.valueOf(response.getBody()));
    assertNull(response.getBody());
  }

  /** 让最终删除触发外键冲突，异常时也清理本次隔离库的触发器。 */
  protected void rejectDeleteConflict(String table, String path, String admin) {
    jdbc.execute(
        "CREATE TRIGGER reject_delete BEFORE DELETE ON " + table + " FOR EACH ROW"
            + " SIGNAL SQLSTATE '23000' SET MYSQL_ERRNO=1451, MESSAGE_TEXT='isolated delete conflict'");
    try {
      String message = rejected(path, admin, 409, "DATA_CONFLICT");
      assertFalse(message.isBlank());
      assertFalse(message.contains("isolated delete conflict"));
    } finally {
      jdbc.execute("DROP TRIGGER reject_delete");
    }
  }

  /** 同时核对拒绝的 HTTP 状态与业务原因，返回可供管理员阅读的错误说明。 */
  protected String rejected(String path, String bearer, int status, String code) {
    ResponseEntity<JsonNode> response = call(HttpMethod.DELETE, path, bearer, null);
    assertEquals(status, response.getStatusCode().value(), String.valueOf(response.getBody()));
    assertEquals(code, response.getBody().path("code").asText());
    return response.getBody().path("message").asText();
  }

  /** 管理员的其他编辑权不代替删除权。改变直接关系后按真实格式重新签名。 */
  protected void revokeAdminPermission(String code) {
    assertEquals(1, jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=1 AND permission_id IN"
            + " (SELECT id FROM permissions WHERE code=?)", code));
    fixtureData().rolePermissions(1);
  }

  /** 身份、实际授权、可信根、管理级别和编号边界分别独立验证。 */
  protected void checkAccess(LongFunction<String> path, long target, String permission) {
    String uri = path.apply(target);
    String admin = token(1);
    assertEquals(401, call(HttpMethod.DELETE, uri, "", null).getStatusCode().value());
    for (long illegal : new long[] {0L, 9007199254740992L}) {
      assertEquals(400, call(HttpMethod.DELETE, path.apply(illegal), admin, null)
          .getStatusCode().value());
    }
    revokeAdminPermission(permission);
    rejected(uri, admin, 403, "PERMISSION_DENIED");

    jdbc.update("INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code=?", permission);
    fixtureData().rolePermissions(2);
    rejected(uri, token(2), 403, "MANAGEMENT_SCOPE_DENIED");
    String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id=2", String.class);
    fixtureData().user(5L, "stage4-5", hash, "根直属经理", null, "经理", 1L, true);
    jdbc.update("INSERT INTO user_roles VALUES(5,2)");
    fixtureData().userRoles(5);
    rejected(uri, token(5), 403, "MANAGEMENT_SCOPE_DENIED");
  }
}
