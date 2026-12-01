package com.municipal.rbaccore.r14;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.ddd.JpaRoleRepositoryAdapter;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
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

/** 核对角色查询和维护资格。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R14RoleMaintenanceHttpTest extends RoleManagementHttpFixture {
  /** 所属筛选在数据库分页前生效，应用预置通过领域仓储保存后完整往返。 */
  @Test
  @DisplayName("TC-R14 角色所属筛选及应用预置来源真实MySQL往返")
  void R14_RoleOwnershipAndPresetRoundTrip() throws Exception {
    String admin = token("t09-admin");
    long departmentRole =
        success(
                request(
                    "POST",
                    ROLES,
                    admin,
                    Map.of(
                        "code",
                        "r28-dept",
                        "name",
                        "部门角色",
                        "type",
                        "DEPARTMENT_CUSTOM",
                        "ownerDepartmentId",
                        childId)),
                201)
            .path("id")
            .asLong();
    JsonNode page =
        success(request("GET", ROLES + "?ownerDepartmentId=" + childId, admin, null), 200);
    assertEquals(1, page.path("total").asLong());
    assertEquals(departmentRole, page.path("items").get(0).path("id").asLong());
    assertEquals(
        "已维护部门角色",
        success(request("PATCH", role(departmentRole), admin, Map.of("name", "已维护部门角色")), 200)
            .path("name")
            .asText());
    assertEquals(
        0,
        success(request("GET", ROLES + "?ownerDepartmentId=" + rootId, admin, null), 200)
            .path("total")
            .asLong());
    long preset =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  JpaRoleRepositoryAdapter repository =
                      new com.municipal.rbaccore.infrastructure.persistence.ddd
                          .JpaRoleRepositoryAdapter(roles, permissions, departments, systems, users);
                  ApplicationSystem source = new ApplicationSystem(systemId, "rbac", "权限系统", true);
                  Role role =
                      new Role(
                          null,
                          "r28-preset",
                          "应用预置",
                          null,
                          true,
                          Set.of(),
                          Role.Type.APPLICATION_PRESET,
                          null,
                          source);
                  Role saved = repository.save(role);
                  assertEquals(source.id(), saved.application().id());
                  assertNull(saved.managementLevel());
                  com.municipal.rbaccore.infrastructure.persistence.ddd
                          .JpaAuthorizationRepositoryAdapter
                      authorization =
                          new com.municipal.rbaccore.infrastructure.persistence.ddd
                              .JpaAuthorizationRepositoryAdapter(users, roles, departments);
                  assertTrue(
                      authorization
                          .candidates(
                              new AuthorizationFacts.AssignableRoleCriteria(
                                  1, false, Set.of(), "r28-preset", 0, 20))
                          .items()
                          .isEmpty());
                  return saved.id();
                });
    JsonNode presets =
        success(request("GET", ROLES + "?type=APPLICATION_PRESET", admin, null), 200);
    assertEquals(preset, presets.path("items").get(0).path("id").asLong());
    assertEquals(systemId, presets.path("items").get(0).path("applicationId").asLong());
    assertFalse(presets.path("items").get(0).path("applicationName").asText().isBlank());
  }

  /** 必要定义操作与直接权限读回遵守契约，无额外角色字段。 */
  @Test
  @DisplayName("TC-R14 新建空角色、改名启停和权限保存读回")
  void R14_RoleLifecycle() throws Exception {
    String admin = token("t09-admin");
    JsonNode created =
        success(request("POST", ROLES, admin, Map.of("code", " new-role ", "name", " 新角色 ")), 201);
    long id = created.get("id").asLong();
    assertEquals("new-role", created.get("code").asText());
    assertEquals("新角色", created.get("name").asText());
    assertTrue(created.get("enabled").asBoolean());
    assertEquals(10, created.size());
    assertEquals("GLOBAL_CUSTOM", created.get("type").asText());
    assertEquals(0, success(request("GET", selected(id), admin, null), 200).get("ids").size());
    JsonNode renamed = success(request("PATCH", role(id), admin, Map.of("name", " 更名 ")), 200);
    assertEquals("更名", renamed.get("name").asText());
    assertTrue(renamed.get("enabled").asBoolean());
    assertEquals("new-role", renamed.get("code").asText());

    success(request("PATCH", role(id), admin, Map.of("enabled", false)), 200);
    List<Long> ids =
        List.of(permissionIds.get("rbac.logs.read"), permissionIds.get("rbac.users.read"));
    JsonNode saved = success(request("PUT", selected(id), admin, Map.of("ids", ids)), 200);
    assertEquals(id, saved.get("roleId").asLong());
    assertEquals(ids.stream().sorted().toList(), savedIds(id));

    success(request("PUT", selected(id), admin, Map.of("ids", ids)), 200);
    assertEquals(2, savedIds(id).size());
    assertEquals(saved, success(request("GET", selected(id), admin, null), 200));

    success(request("PUT", selected(id), admin, Map.of("ids", List.of())), 200);
    assertTrue(savedIds(id).isEmpty());
  }

  /** 实际MySQL二进制排序规则和唯一索引共同决定编码相等。 */
  @Test
  @DisplayName("TC-R14 编码trim判重与MySQL大小写重音语义一致")
  void R14_CodeUniqueness() throws Exception {
    String admin = token("t09-admin");
    for (String code : List.of("Cafe", "cafe", "café")) create(admin, code, code);
    assertError(
        request("POST", ROLES, admin, Map.of("code", " Cafe ", "name", "不能覆盖")),
        409,
        "DATA_CONFLICT");
    assertEquals(4, roles.count());
    assertEquals(
        "Cafe", jdbc.queryForObject("SELECT name FROM roles WHERE code='Cafe'", String.class));
    assertEquals(
        "utf8mb4_0900_bin",
        jdbc.queryForObject(
            "SELECT COLLATION_NAME FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE()"
                + " AND TABLE_NAME='roles' AND COLUMN_NAME='code'",
            String.class));
  }

  /** 只有规定字段和严格类型可以进入Service，null和空PATCH均拒绝。 */
  @Test
  @DisplayName("TC-R14 拒绝非法定义、未知字段及隐式类型转换")
  void R14_RejectsInvalidDefinitions() throws Exception {
    String admin = token("t09-admin");
    long target = create(admin, "target", "初始名称");
    for (Object body :
        List.of(
            Map.of(),
            Map.of("code", "x"),
            Map.of("code", " ", "name", "n"),
            Map.of("code", "x".repeat(101), "name", "n"),
            Map.of("code", 123, "name", "n"),
            Map.of("code", "x", "name", "n", "enabled", false))) {
      assertError(request("POST", ROLES, admin, body), 400, "INVALID_ARGUMENT");
    }
    for (Object body :
        List.of(
            Map.of(),
            Map.of("name", " "),
            Map.of("name", "x".repeat(101)),
            Map.of("enabled", "true"),
            Map.of("enabled", 1),
            Map.of("code", "changed"),
            Map.of("name", "n", "id", target),
            Map.of("nonEmptyPatch", true),
            Collections.singletonMap("name", null),
            Collections.singletonMap("enabled", null))) {
      assertError(request("PATCH", role(target), admin, body), 400, "INVALID_ARGUMENT");
    }
    assertEquals(
        "初始名称", jdbc.queryForObject("SELECT name FROM roles WHERE id=?", String.class, target));
    for (String path :
        List.of(
            ROLES + "?page=-1",
            ROLES + "?page=1.5",
            ROLES + "?size=0",
            ROLES + "?size=101",
            ROLES + "?enabled=1",
            ROLES + "?enabled=TRUE",
            ROLES + "?q=" + "x".repeat(101),
            selected(0),
            selected(9007199254740992L),
            ROLES + "/1.5/permissions")) {
      assertError(request("GET", path, admin, null), 400, "INVALID_ARGUMENT");
    }
    for (String method : List.of("GET", "PUT", "PATCH")) {
      String path = method.equals("PATCH") ? role(99999999) : selected(99999999);
      Object body =
          method.equals("GET")
              ? null
              : method.equals("PUT") ? Map.of("ids", List.of()) : Map.of("name", "new");
      assertError(request(method, path, admin, body), 404, "RESOURCE_NOT_FOUND");
    }
  }

  /** 角色文本的全角及不换行空白与原型的首尾清理一致。 */
  @Test
  @DisplayName("TC-R14 角色编码、名称及搜索统一清理首尾Unicode空白")
  void R14_NormalizesRoleText() throws Exception {
    String admin = token("t09-admin");
    long target = create(admin, "unicode-target", "初始名称");
    assertError(
        request("PATCH", role(target), admin, Map.of("name", "\u3000")), 400, "INVALID_ARGUMENT");
    assertError(
        request("POST", ROLES, admin, Map.of("code", "\u00a0", "name", "空白编码")),
        400,
        "INVALID_ARGUMENT");
    JsonNode created =
        success(
            request(
                "POST",
                ROLES,
                admin,
                Map.of("code", "\u3000unicode-role\u00a0", "name", "\u00a0旧名称\u3000")),
            201);
    assertEquals("unicode-role", created.get("code").asText());
    assertEquals("旧名称", created.get("name").asText());
    JsonNode renamed =
        success(request("PATCH", role(target), admin, Map.of("name", "\u3000新名称\u00a0")), 200);
    assertEquals("新名称", renamed.get("name").asText());
    assertEquals(
        1,
        success(request("GET", ROLES + "?q=%E3%80%80unicode-role%C2%A0", admin, null), 200)
            .get("total")
            .asInt());
  }

  /** 一个请求体只接受一个合法JSON值，失败保留角色及授权。 */
  @Test
  @DisplayName("TC-R14 拒绝JSON对象后的多余内容且保留原授权")
  void R14_RejectsTrailingJson() throws Exception {
    String admin = token("t09-admin");
    long permissionId = permissionIds.get("rbac.roles.read");
    long target = account("t09-trailing", rootId, List.of(permissionId));
    assertError(
        rawRequest("PUT", selected(target), admin, "{\"ids\":[]} {\"ids\":[12]}"),
        400,
        "INVALID_ARGUMENT");
    assertError(
        rawRequest("PATCH", role(target), admin, "{\"enabled\":false} trailing"),
        400,
        "INVALID_ARGUMENT");
    assertEquals(
        List.of(permissionId, permissionIds.get("rbac.login")).stream().sorted().toList(),
        savedIds(target));
    assertTrue(jdbc.queryForObject("SELECT enabled FROM roles WHERE id=?", Boolean.class, target));
  }

  /** 关联数组先完整验证，已停用项可读可移除但不能重新授予。 */
  @Test
  @DisplayName("TC-R14 非法权限数组及停用权限不产生部分替换")
  void R14_RejectsInvalidPermissionSets() throws Exception {
    String admin = token("t09-admin");
    long userRead = permissionIds.get("rbac.users.read");
    long retired = permissionIds.get("rbac.logs.read");
    long target = account("t09-target", rootId, List.of(userRead, retired));
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=?", retired);
    assertEquals(3, success(request("GET", selected(target), admin, null), 200).get("ids").size());
    for (Object body :
        List.of(
            Map.of(),
            Collections.singletonMap("ids", null),
            Map.of("ids", 1),
            Map.of("ids", List.of(userRead, userRead)),
            Map.of("ids", Arrays.asList(userRead, null)),
            Map.of("ids", List.of("1")),
            Map.of("ids", List.of(1.5)),
            Map.of("ids", List.of(-1)),
            Map.of("ids", List.of(userRead, 99999999L)),
            Map.of("ids", List.of(retired)),
            Map.of("ids", List.of(), "uniqueIds", true))) {
      assertError(request("PUT", selected(target), admin, body), 400, "INVALID_ARGUMENT");
      assertEquals(
          List.of(userRead, retired, permissionIds.get("rbac.login")).stream().sorted().toList(),
          savedIds(target));
    }

    success(request("PUT", selected(target), admin, Map.of("ids", List.of(userRead))), 200);
    assertEquals(List.of(userRead), savedIds(target));
  }

  /** 所有新增端点先验证身份、实际API和根范围，再解析输入。 */
  @Test
  @DisplayName("TC-R14 无权及部门账号不能通过非法输入或角色名称绕过拒绝")
  void R14_AccessPrecedesValidation() throws Exception {
    account("t09-reader", rootId, List.of(permissionIds.get("rbac.roles.read")));
    account("t09-department", childId, new ArrayList<>(permissionIds.values()));
    account("t09-no-role-api", rootId, List.of(permissionIds.get("rbac.users.read")));
    String reader = token("t09-reader");
    String department = token("t09-department");
    String noAccess = token("t09-no-role-api");
    List<String[]> routes =
        List.of(
            new String[] {"GET", ROLES + "?size=0"},
            new String[] {"GET", selected(0)},
            new String[] {"POST", ROLES},
            new String[] {"PATCH", role(0)},
            new String[] {"PUT", selected(0)});
    for (String[] route : routes) {
      Object body = route[0].equals("GET") ? null : Map.of();
      assertError(request(route[0], route[1], null, body), 401, "AUTHENTICATION_REQUIRED");
      assertError(request(route[0], route[1], noAccess, body), 403, "PERMISSION_DENIED");
      assertError(
          request(route[0], route[1], department, body),
          route[0].equals("GET") ? 400 : 403,
          route[0].equals("GET") ? "INVALID_ARGUMENT" : "MANAGEMENT_SCOPE_DENIED");
    }
    assertEquals(200, request("GET", ROLES, reader, null).getStatusCode().value());
    assertError(request("GET", TREE, reader, null), 403, "PERMISSION_DENIED");
    ResponseEntity<String> denied = request("POST", ROLES, reader, Map.of());
    assertError(denied, 403, "PERMISSION_DENIED");
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_id=?",
            Integer.class,
            denied.getHeaders().getFirst("X-Request-Id")));
  }

  /** 管理员显式建立所属部门角色，类型和归属由持久化真值读回。 */
  @Test
  @DisplayName("TC-R14 部门自定义角色具有明确类型和所属部门，默认空权限且不提升级别")
  void R14_CreatesDepartmentRole() throws Exception {
    String admin = token("t09-admin");
    JsonNode created =
        success(
            request(
                "POST",
                ROLES,
                admin,
                Map.of(
                    "code",
                    "t09-department-custom",
                    "name",
                    "工程资料查看",
                    "type",
                    "DEPARTMENT_CUSTOM",
                    "ownerDepartmentId",
                    childId)),
            201);
    assertEquals("DEPARTMENT_CUSTOM", created.path("type").asText());
    assertEquals(childId, created.path("ownerDepartmentId").asLong());
    assertTrue(created.path("managementLevel").isNull());
    assertEquals(
        0,
        success(request("GET", selected(created.path("id").asLong()), admin, null), 200)
            .path("ids")
            .size());
  }

  /** A08-4：同组接口中只授予列表路由，详情仍单独拒绝。 */
  @Test
  @DisplayName("TC-R14 单端点授权不会放行同组角色权限详情")
  void R14_RequiresPermissionForEachEndpoint() throws Exception {
    long listOnly =
        alternativePermission(
            "t09-role-list-only",
            "rbac.roles.read",
            api -> "GET".equals(api.getHttpMethod()) && ROLES.equals(api.getPathTemplate()));
    account("t09-list-reader", rootId, List.of(listOnly));
    String reader = token("t09-list-reader");

    success(request("GET", ROLES, reader, null), 200);
    assertError(request("GET", selected(adminRoleId), reader, null), 403, "PERMISSION_DENIED");
  }

  /** 被授权的普通员工可筛选其他部门的角色并读回权限。 */
  @Test
  @DisplayName("TC-R14 普通员工按实际读取 API 查询其他部门的角色")
  void R14_ReadsRolesAcrossDepartments() throws Exception {
    String admin = token("t09-admin");
    long permission = permissionIds.get("rbac.roles.read");
    account("t09-local-reader", childId,
        List.of(permission, permissionIds.get("rbac.roles.permissions.read")));
    String reader = token("t09-local-reader");
    JsonNode role = success(request("POST", ROLES, admin, Map.of(
        "code", "t09-root-role",
        "name", "总部部门角色",
        "type", "DEPARTMENT_CUSTOM",
        "ownerDepartmentId", rootId)), 201);
    long id = role.path("id").asLong();
    success(request("PUT", selected(id), admin, Map.of("ids", List.of(permission))), 200);
    JsonNode page = success(request("GET", ROLES + "?type=DEPARTMENT_CUSTOM&ownerDepartmentId="
        + rootId, reader, null), 200);
    assertEquals(1, page.path("total").asLong());
    assertEquals(id, page.path("items").get(0).path("id").asLong());
    assertEquals(permission, success(request("GET", selected(id), reader, null), 200)
        .path("ids").get(0).asLong());
    assertFalse(success(request("GET", selected(adminRoleId), reader, null), 200)
        .path("ids").isEmpty());
    assertError(request("GET", selected(99999999), reader, null), 404, "RESOURCE_NOT_FOUND");
  }

  /** 唯一编码同时创建也必须保留一份定义，重复请求不能覆盖首次名称。 */
  @Test
  @DisplayName("TC-R14 并发创建同编码返回一次201与一次409")
  void R14_SerializesDuplicateCreation() throws Exception {
    String admin = token("t09-admin");
    assertEquals(
        List.of(201, 409),
        concurrently(
            () -> request("POST", ROLES, admin, Map.of("code", "same", "name", "first")),
            () -> request("POST", ROLES, admin, Map.of("code", "same", "name", "second"))));
    assertEquals(
        1, jdbc.queryForObject("SELECT count(*) FROM roles WHERE code='same'", Integer.class));
  }
}
