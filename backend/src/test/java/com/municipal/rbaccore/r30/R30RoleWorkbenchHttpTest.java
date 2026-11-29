package com.municipal.rbaccore.r30;

import static org.junit.jupiter.api.Assertions.*;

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

/** 核对工作台相关角色接口和错误响应。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R30RoleWorkbenchHttpTest extends RoleManagementHttpFixture {
  /** 默认操作权限无需改映射即可独立授予，列表、新建及配置详情互不放行。 */
  @Test
  @DisplayName("TC-R30 默认目录按按钮独立授权，不因同页关系放行其他操作")
  void R30_DefaultOperationsAreIndependent() throws Exception {
    account("t09-atomic-reader", rootId, List.of(permissionIds.get("rbac.roles.read")));
    String reader = token("t09-atomic-reader");
    success(request("GET", ROLES, reader, null), 200);
    assertError(request("GET", selected(adminRoleId), reader, null), 403, "PERMISSION_DENIED");
    assertError(
        request("POST", ROLES, reader, Map.of("code", "atomic-denied", "name", "拒绝创建")),
        403,
        "PERMISSION_DENIED");
    account("t09-atomic-creator", rootId, List.of(permissionIds.get("rbac.roles.create")));
    String creator = token("t09-atomic-creator");
    success(request("POST", ROLES, creator, Map.of("code", "atomic-created", "name", "独立创建")), 201);
    assertError(request("GET", ROLES, creator, null), 403, "PERMISSION_DENIED");
    assertError(
        request("PATCH", role(adminRoleId), creator, Map.of("name", "越权改名")),
        403,
        "PERMISSION_DENIED");
  }
}
