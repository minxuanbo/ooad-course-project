package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对有效授权链及当前账号状态对受控操作的影响。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R05RoleAuthorizationHttpTest extends RoleManagementHttpFixture {
  /** 停用保留关联并阻止登录，启用恢复按当前有效链判断。 */
  @Test
  @DisplayName("TC-R05 角色启停和停用期间配权均使用最新状态")
  void R05_RoleEnablement() throws Exception {
    String admin = token("t09-admin");
    long target = account("t09-switch", rootId, List.of(permissionIds.get("rbac.users.read")));
    String member = token("t09-switch");

    success(request("PATCH", role(target), admin, Map.of("enabled", false)), 200);
    assertError(request("GET", USERS, member, null), 403, "MANAGEMENT_ACCESS_DENIED");
    assertError(login("t09-switch"), 403, "MANAGEMENT_ACCESS_DENIED");

    success(
        request(
            "PUT",
            selected(target),
            admin,
            Map.of(
                "ids",
                List.of(permissionIds.get("rbac.logs.read"), permissionIds.get("rbac.login")))),
        200);
    assertError(login("t09-switch"), 403, "MANAGEMENT_ACCESS_DENIED");

    success(request("PATCH", role(target), admin, Map.of("enabled", true)), 200);
    assertEquals(200, request("GET", LOGS, member, null).getStatusCode().value());
    assertError(request("GET", USERS, member, null), 403, "PERMISSION_DENIED");
  }

  /** 实际路由可由任意有效权限覆盖，不绑定目录权限编码或角色名称。 */
  @Test
  @DisplayName("TC-R05 任一权限映射实际API即可放行，完整K采用同一OR语义")
  void R05_HonorsAlternativeApiMappings() throws Exception {
    long alternative = alternativePermission("t09-alternative-read", "rbac.roles.read");
    long detail = alternativePermission("t09-alternative-detail", "rbac.roles.permissions.read");
    account("t09-api-reader", rootId, List.of(alternative, detail));
    String reader = token("t09-api-reader");

    success(request("GET", ROLES, reader, null), 200);

    success(request("GET", selected(adminRoleId), reader, null), 200);
    assertError(
        request("POST", ROLES, reader, Map.of("code", "x", "name", "x")), 403, "PERMISSION_DENIED");
    String admin = token("t09-admin");
    List<Long> original = savedIds(adminRoleId);
    List<Long> replacement = new ArrayList<>(original);
    replacement.remove(permissionIds.get("rbac.roles.read"));
    replacement.add(alternative);

    success(request("PUT", selected(adminRoleId), admin, Map.of("ids", replacement)), 200);

    success(request("GET", ROLES, admin, null), 200);
  }

  /** 父节点启停不级联直接按钮授权，其他启用角色仍可提供相同API。 */
  @Test
  @DisplayName("TC-R05 父菜单不隐含授权、多角色OR及无角色准入")
  void R05_KeepsDirectSelectionSemantics() throws Exception {
    String admin = token("t09-admin");
    long read = permissionIds.get("rbac.users.read");
    long first = account("t09-multi", childId, List.of(read));
    long second =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  RoleEntity role = roles.save(new RoleEntity("t09-second", "另一个角色"));
                  role.grantPermission(permissions.findById(read).orElseThrow());
                  role.grantPermission(
                      permissions.findById(permissionIds.get("rbac.login")).orElseThrow());
                  Long userId =
                      jdbc.queryForObject(
                          "SELECT id FROM users WHERE username='t09-multi'", Long.class);
                  users.findById(userId).orElseThrow().assignRole(role);
                  return role.getId();
                });
    String member = token("t09-multi");

    success(
        request(
            "PUT",
            selected(first),
            admin,
            Map.of("ids", List.of(permissionIds.get("rbac.workspace")))),
        200);

    success(
        request(
            "PATCH",
            PERMISSIONS + "/" + permissionIds.get("rbac.workspace"),
            admin,
            Map.of("enabled", false)),
        200);

    success(request("GET", USERS, member, null), 200);

    success(request("PATCH", role(second), admin, Map.of("enabled", false)), 200);
    assertError(request("GET", USERS, member, null), 403, "MANAGEMENT_ACCESS_DENIED");
    assertError(login("t09-multi"), 403, "MANAGEMENT_ACCESS_DENIED");
    jdbc.update(
        "DELETE FROM user_roles WHERE user_id=(SELECT id FROM users WHERE username='t09-multi')");
    fixtureData().userRoles(jdbc.queryForObject(
        "SELECT id FROM users WHERE username='t09-multi'", Long.class));
    assertError(login("t09-multi"), 403, "MANAGEMENT_ACCESS_DENIED");
  }

  /** 系统整体停用后无法继续用旧令牌配置角色，已有授权关系保持不变。 */
  @Test
  @DisplayName("TC-R05 不可用系统拒绝角色写入和再次管理登录")
  void R05_RejectsDisabledSystem() throws Exception {
    String admin = token("t09-admin");
    List<Long> original = savedIds(adminRoleId);
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=?", systemId);
    assertError(
        request("PUT", selected(adminRoleId), admin, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_ACCESS_DENIED");
    assertError(login("t09-admin"), 403, "MANAGEMENT_ACCESS_DENIED");
    assertEquals(original, savedIds(adminRoleId));
  }
}
