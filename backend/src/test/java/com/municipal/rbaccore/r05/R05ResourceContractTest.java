package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 验证资源授权来源与当前会话权限的实时关系。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R05ResourceContractTest extends ResourceContractFixture {
  /** 原映射在写入失败后仍支持同一会话，只有成功撤销才会失去读取权。 */
  @Test
  @DisplayName("TC-R05 映射事务失败后原令牌仍能访问，提交撤销后立即拒绝")
  void R05_RollbackPreservesAccess() throws Exception {
    String admin = token("t07-admin");
    long usersApi = apiIds.get(new RbacCatalog.Route("GET", USERS));
    long logsApi = apiIds.get(new RbacCatalog.Route("GET", LOGS));
    long source = extraPermission("t07-rollback", PermissionType.BUTTON, List.of(usersApi));
    account("t07-rollback-user", rootId, List.of(source));
    String probe = token("t07-rollback-user");
    assertEquals(200, request("GET", USERS, probe, null).getStatusCode().value());
    jdbc.execute(
        "CREATE TRIGGER r04_fail_mapping BEFORE INSERT ON permission_apis FOR EACH ROW BEGIN IF"
            + " NEW.permission_id=" + source + " AND NEW.api_id=" + logsApi
            + " THEN SIGNAL SQLSTATE '23000' SET MYSQL_ERRNO=1062,MESSAGE_TEXT='R05 conflict';"
            + " END IF; END");
    try {
      assertError(request("PUT", mapping(source), admin, Map.of("ids", List.of(logsApi))),
          409, "DATA_CONFLICT");
      assertEquals(List.of(usersApi), savedApiIds(source));
      assertEquals(200, request("GET", USERS, probe, null).getStatusCode().value());
      assertError(request("GET", LOGS, probe, null), 403, "PERMISSION_DENIED");
    } finally {
      jdbc.execute("DROP TRIGGER r04_fail_mapping");
    }
    data(request("PUT", mapping(source), admin, Map.of("ids", List.of())));
    assertError(request("GET", USERS, probe, null), 403, "PERMISSION_DENIED");
  }

  /** API复用按OR，原映射撤销或API启停后同一Bearer即刻反映实际权限。 */
  @Test
  @DisplayName("TC-R05 多权限API复用与撤映射启停实时生效")
  void R05_ChangesActualAuthorizationImmediately() throws Exception {
    String admin = token("t07-admin");
    long usersApi = apiIds.get(new RbacCatalog.Route("GET", USERS));
    long alternate = extraPermission("t07-alternate", PermissionType.BUTTON, List.of(usersApi));
    account("t07-probe", rootId, List.of(alternate));
    jdbc.update(
        "INSERT INTO role_permissions(role_id,permission_id) SELECT id,? FROM roles WHERE"
            + " code='t07-admin'",
        alternate);
    fixtureData().rolePermissions(jdbc.queryForObject(
        "SELECT id FROM roles WHERE code='t07-admin'", Long.class));
    String probe = token("t07-probe");
    long source = permissionIds.get("rbac.users.read");
    List<Long> original = savedApiIds(source);
    data(
        request(
            "PUT",
            mapping(source),
            admin,
            Map.of("ids", original.stream().filter(id -> id != usersApi).toList())));
    assertEquals(200, request("GET", USERS, probe, null).getStatusCode().value());
    data(request("PUT", mapping(source), admin, Map.of("ids", original)));
    data(request("PUT", mapping(alternate), admin, Map.of("ids", List.of())));
    assertError(request("GET", USERS, probe, null), 403, "PERMISSION_DENIED");
    // 登录资格独立，失去业务读取权限后仍可进入空工作台。
    assertEquals(
        200,
        request("POST", LOGIN, null, Map.of("account", "t07-probe", "password", PASSWORD))
            .getStatusCode()
            .value());
    long logsApi = apiIds.get(new RbacCatalog.Route("GET", LOGS));
    data(request("PATCH", APIS + "/" + logsApi, admin, Map.of("enabled", false)));
    assertError(request("GET", LOGS, admin, null), 403, "PERMISSION_DENIED");
    JsonNode retained =
        data(request("GET", mapping(permissionIds.get("rbac.logs.read")), admin, null));
    assertEquals(1, retained.get("ids").size());
    assertFalse(retained.get("items").get(0).get("enabled").asBoolean());
    data(request("PATCH", APIS + "/" + logsApi, admin, Map.of("enabled", true)));
    assertEquals(200, request("GET", LOGS, admin, null).getStatusCode().value());
  }
}
