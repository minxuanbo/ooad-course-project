package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对可授角色、权限子集及目标归属。 */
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
class R15PersonnelRoleGrantHttpTest extends PersonnelManagementHttpFixture {
  /** 候选只返回启用且有效权限为本人子集的角色，搜索与分页同谓词。 */
  @Test
  @DisplayName("TC-R15 候选角色按本人有效权限子集计算")
  void R15_AssignableRolesAreSubsetOfActor() throws Exception {
    role("t11-logs", List.of(permissionIds.get("rbac.logs.read")), true);
    role("t11-roles-only", List.of(permissionIds.get("rbac.roles.read")), true);
    role("t11-disabled-hr", List.of(permissionIds.get("rbac.users.read")), false);
    String dept = token(DEPT);
    JsonNode page =
        success(request("GET", assignable(employeeUserId) + "?size=100", dept, null), 200);
    List<String> codes = new ArrayList<>();
    page.get("items").forEach(item -> codes.add(item.get("code").asText()));
    assertTrue(codes.contains("t11-personnel"), codes.toString());
    assertFalse(codes.contains("t11-full"), codes.toString());
    assertFalse(codes.contains("t11-child-k"), codes.toString());
    assertFalse(codes.contains("t11-logs"), codes.toString());
    assertFalse(codes.contains("t11-disabled-hr"), codes.toString());
    assertTrue(page.get("total").asInt() >= 1);
    assertEquals(page.get("total").asInt(), codes.size());
    page.get("items").forEach(item -> assertTrue(item.get("enabled").asBoolean()));

    JsonNode searched =
        success(request("GET", assignable(employeeUserId) + "?q=PERSON", dept, null), 200);
    assertEquals(1, searched.get("total").asInt());
    assertEquals("t11-personnel", searched.get("items").get(0).get("code").asText());
    assertEquals(
        0,
        success(request("GET", assignable(employeeUserId) + "?q=absent", dept, null), 200)
            .get("total")
            .asInt());
    JsonNode paged =
        success(request("GET", assignable(employeeUserId) + "?size=1&page=0", dept, null), 200);
    assertEquals(1, paged.get("items").size());
    assertEquals(searched.get("total").asInt(), paged.get("total").asInt());

    String root = token(ROOT);
    JsonNode rootCandidates =
        success(request("GET", assignable(employeeUserId) + "?size=100", root, null), 200);
    assertTrue(rootCandidates.get("total").asInt() >= 5);
    assertError(
        request("GET", assignable(siblingUserId), dept, null), 403, "MANAGEMENT_SCOPE_DENIED");
  }

  /** 整体替换、空选清空以及非法/超权/停用角色全部失败且不改变已保存状态。 */
  @Test
  @DisplayName("TC-R15 角色整体替换、幂等与整组校验")
  void R15_ReplacesRolesAtomically() throws Exception {
    String root = token(ROOT);
    JsonNode assigned =
        success(
            request(
                "PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(personnelRoleId))),
            200);
    assertEquals(List.of(personnelRoleId), longs(assigned.get("roleIds")));
    assertStoredUser(assigned, employeeUserId);
    assertTrue(assigned.get("enabled").asBoolean());
    assertEquals(6, assigned.size());

    success(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(personnelRoleId))),
        200);
    assertEquals(List.of(personnelRoleId), savedRoleIds(employeeUserId));

    long logs = role("t11-logs", List.of(permissionIds.get("rbac.logs.read")), true);

    success(
        request(
            "PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(logs, personnelRoleId))),
        200);
    assertEquals(List.of(personnelRoleId, logs), savedRoleIds(employeeUserId));

    success(request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of())), 200);
    assertTrue(savedRoleIds(employeeUserId).isEmpty());

    long disabled = role("t11-disabled", List.of(permissionIds.get("rbac.users.read")), false);
    assertError(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(disabled))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request(
            "PUT",
            userRoles(employeeUserId),
            root,
            Map.of("ids", List.of(personnelRoleId, personnelRoleId))),
        400,
        "INVALID_ARGUMENT");
    assertError(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(900000001L))),
        400,
        "INVALID_ARGUMENT");
    assertError(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of("x"))),
        400,
        "INVALID_ARGUMENT");

    String dept = token(DEPT);
    assertError(
        request("PUT", userRoles(employeeUserId), dept, Map.of("ids", List.of(fullRoleId))),
        403,
        "MANAGEMENT_SCOPE_DENIED");

    success(
        request("PUT", userRoles(employeeUserId), dept, Map.of("ids", List.of(personnelRoleId))),
        200);
    assertError(
        request("PUT", userRoles(siblingUserId), dept, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertEquals(List.of(personnelRoleId), savedRoleIds(employeeUserId));
    assertTrue(savedRoleIds(siblingUserId).isEmpty());
  }

  /** 同路径的不同权限仍是不同授权，候选和保存都必须满足实际权限子集。 */
  @Test
  @DisplayName("TC-R15 相同API不代表可以授出本人未拥有的有效权限")
  void R15_RejectsDifferentPermissionForSameApi() throws Exception {
    long alias = permission("t11-alias", false);
    long aliasRole = role("t11-alias-role", List.of(alias), true);
    String dept = token(DEPT);
    JsonNode page =
        success(request("GET", assignable(employeeUserId) + "?size=100", dept, null), 200);
    for (JsonNode item : page.get("items")) assertNotEquals(aliasRole, item.get("id").asLong());
    assertError(
        request("PUT", userRoles(employeeUserId), dept, Map.of("ids", List.of(aliasRole))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
    long stale = role("t11-stale-candidate", List.of(permissionIds.get("rbac.users.read")), true);
    assertEquals(
        1,
        success(
                request("GET", assignable(employeeUserId) + "?q=t11-stale-candidate", dept, null),
                200)
            .get("total")
            .asInt());

    success(
        request(
            "PUT",
            ROLES + "/" + stale + "/permissions",
            token(ROOT),
            Map.of("ids", List.of(permissionIds.get("rbac.users.read"), alias))),
        200);
    assertEquals(
        0,
        success(
                request("GET", assignable(employeeUserId) + "?q=t11-stale-candidate", dept, null),
                200)
            .get("total")
            .asInt());
    assertError(
        request("PUT", userRoles(employeeUserId), dept, Map.of("ids", List.of(stale))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
  }

  /** 外系统及混合角色的有效权限不能被系统过滤丢弃后伪装成合法空集。 */
  @Test
  @DisplayName("TC-R15 外系统及混合角色不出现在候选且不能保存")
  void R15_RejectsExternalRoleGrants() throws Exception {
    long foreign = permission("t11-foreign", true);
    long foreignRole = role("t11-foreign-role", List.of(foreign), true);
    long mixedRole =
        role("t11-mixed-role", List.of(foreign, permissionIds.get("rbac.users.read")), true);
    String root = token(ROOT);
    JsonNode page =
        success(request("GET", assignable(employeeUserId) + "?size=100", root, null), 200);
    for (JsonNode item : page.get("items")) {
      assertNotEquals(foreignRole, item.get("id").asLong());
      assertNotEquals(mixedRole, item.get("id").asLong());
    }
    for (Long id : List.of(foreignRole, mixedRole)) {
      assertError(
          request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(id))),
          403,
          "MANAGEMENT_SCOPE_DENIED");
    }
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
  }

  /** 停用外部应用仍可预配置角色，人员分配仍须持有该应用的计划权限。 */
  @Test
  @DisplayName("TC-R15 停用外部应用的角色分配仍须满足授权子集")
  void R15_PlansPermissionsForStoppedApplications() throws Exception {
    long planned = permission("t11-stopped", true);
    jdbc.update("UPDATE systems SET enabled=0, connection_status='PENDING' WHERE code='t11-stopped'");
    long candidate = role("t11-stopped-role", List.of(), true);
    String root = token(ROOT);
    success(
        request("PUT", ROLES + "/" + candidate + "/permissions", root, Map.of("ids", List.of(planned))),
        200);
    String search = assignable(employeeUserId) + "?q=t11-stopped-role";
    assertEquals(0, success(request("GET", search, root, null), 200).path("total").asInt());
    assertError(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(candidate))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertTrue(savedRoleIds(employeeUserId).isEmpty());

    jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)", fullRoleId, planned);
    fixtureData().rolePermissions(fullRoleId);
    assertEquals(1, success(request("GET", search, root, null), 200).path("total").asInt());
    success(request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(candidate))), 200);
    assertEquals(List.of(candidate), savedRoleIds(employeeUserId));
  }

  /** 完整K必须同时满足根归属，不能把范围内的非根人员当成全局维护者。 */
  @Test
  @DisplayName("TC-R15 非根完整K人员可按范围停用调动，无权撤回的角色保持锁定")
  void R15_DoesNotTreatNonRootKUserAsGlobalAdministrator() throws Exception {
    String dept = token(DEPT);

    assertError(
        request("PUT", userRoles(childAdminUserId), dept, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_SCOPE_DENIED");

    success(request("PATCH", status(childAdminUserId), dept, Map.of("enabled", false)), 200);

    success(
        request("PUT", department(childAdminUserId), dept, Map.of("departmentId", grandchildId)),
        200);
    assertEquals(2, completeAdministrators());
  }

  /** 调出可信根后即使保留五级角色，也不能再在子树内授予自定义角色。 */
  @Test
  @DisplayName("TC-R15 只有可信根直属五级人员可以授予自定义角色")
  void R15_RestrictsCustomRolesToRootLevelFive() throws Exception {
    String root = token(ROOT);
    long custom =
        success(
                request(
                    "POST", ROLES, root, Map.of("code", "t11-root-custom", "name", "可信根专属自定义角色")),
                201)
            .get("id")
            .asLong();
    String candidates = assignable(employeeUserId) + "?q=t11-root-custom";
    assertEquals(1, success(request("GET", candidates, root, null), 200).get("total").asInt());
    success(request("PUT", department(rootUserId), root, Map.of("departmentId", childId)), 200);
    assertEquals(0, success(request("GET", candidates, root, null), 200).get("total").asInt());
    assertError(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(custom))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
    success(
        request("PUT", userRoles(employeeUserId), token(ROOT2), Map.of("ids", List.of(custom))),
        200);
    assertEquals(List.of(custom), savedRoleIds(employeeUserId));
  }
}
