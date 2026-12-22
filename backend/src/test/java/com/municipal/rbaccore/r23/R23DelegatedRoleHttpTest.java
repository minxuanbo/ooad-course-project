package com.municipal.rbaccore.r23;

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

/** 验证共享角色挂载至部门后，定义和授权的维护条件随之改变。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R23DelegatedRoleHttpTest extends RoleManagementHttpFixture {
  /** 同一名根部门操作者持有实际写权限，挂载前后仅改变部门可用关系。 */
  @Test
  @DisplayName("TC-R23 共享角色已有部门配置时，根部门四级人员也不能修改定义或权限")
  void R23_RequiresLevelFiveForConfiguredGlobalRole() throws Exception {
    String admin = token("t09-admin");
    long target = create(admin, "r14-shared", "待配置角色");
    long operatorRole =
        account(
            "r14-operator",
            rootId,
            List.of(
                permissionIds.get("rbac.roles.write"),
                permissionIds.get("rbac.roles.permissions.write")));
    jdbc.update("UPDATE roles SET management_level=4 WHERE id=?", operatorRole);
    String operator = token("r14-operator");
    long read = permissionIds.get("rbac.users.read");
    success(request("PATCH", role(target), operator, Map.of("name", "已维护")), 200);
    success(request("PUT", selected(target), operator, Map.of("ids", List.of(read))), 200);

    jdbc.update(
        "INSERT INTO role_department_rules(role_id, department_id, allowed) VALUES (?, ?, 1)",
        target,
        childId);
    assertError(
        request("PATCH", role(target), operator, Map.of("name", "不应生效")),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", selected(target), operator, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertEquals(
        "已维护", jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, target));
    assertEquals(List.of(read), savedIds(target));
    success(request("PATCH", role(target), admin, Map.of("name", "管理员维护")), 200);
    assertEquals(
        "管理员维护", jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, target));
    assertEquals(
        childId,
        jdbc.queryForObject(
            "SELECT department_id FROM role_department_rules WHERE role_id=? AND allowed=1",
            Long.class,
            target));
  }
}
