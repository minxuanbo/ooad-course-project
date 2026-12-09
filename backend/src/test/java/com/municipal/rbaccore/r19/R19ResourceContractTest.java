package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 验证资源权限树与API映射的维护和访问契约。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R19ResourceContractTest extends ResourceContractFixture {
  /** 权限树和映射条目均来自已登记的同应用数据。 */
  @Test
  @DisplayName("TC-R19 查询权限树及完整 API 映射")
  void R19_ReadsTreesAndMappings() throws Exception {
    String token = token("t07-admin");
    JsonNode roots = data(request("GET", TREE, token, null));
    assertEquals(1, roots.size());
    assertEquals(38, roots.get(0).get("children").size());
    assertTrue(roots.get(0).get("parentId").isNull());
    long target = permissionIds.get("rbac.resources.read");
    JsonNode mapping = data(request("GET", mapping(target), token, null));
    assertEquals(1, mapping.get("ids").size());
    assertEquals(1, mapping.get("items").size());
  }

  /** 实际保存后再GET，显式null清父级，缺省字段保持不变。 */
  @Test
  @DisplayName("TC-R19 权限节点PATCH与映射整体替换均持久化")
  void R19_PersistsNodeAndMappingChanges() throws Exception {
    String token = token("t07-admin");
    long target = permissionIds.get("rbac.logs.read");
    long usersApi = apiIds.get(new RbacCatalog.Route("GET", USERS));
    JsonNode original = data(request("GET", mapping(target), token, null));
    List<Long> ids = List.of(original.get("ids").get(0).asLong(), usersApi);
    assertEquals(
        2, data(request("PUT", mapping(target), token, Map.of("ids", ids))).get("ids").size());
    assertEquals(
        2, data(request("PUT", mapping(target), token, Map.of("ids", ids))).get("ids").size());
    assertEquals(2, data(request("GET", mapping(target), token, null)).get("ids").size());
    assertEquals(
        0,
        data(request("PUT", mapping(target), token, Map.of("ids", List.of()))).get("ids").size());
    Map<String, Object> detach = new HashMap<>();
    detach.put("parentId", null);
    JsonNode patched = data(request("PATCH", PERMISSIONS + "/" + target, token, detach));
    assertTrue(patched.get("parentId").isNull());
    assertTrue(patched.get("enabled").asBoolean());
    assertEquals("BUTTON", patched.get("type").asText());
    data(
        request(
            "PATCH", PERMISSIONS + "/" + target, token, Map.of("type", "MENU", "enabled", false)));
    assertEquals(
        false,
        jdbc.queryForObject("SELECT enabled FROM permissions WHERE id=?", Boolean.class, target));
    JsonNode tree = data(request("GET", TREE, token, null));
    assertEquals(2, tree.size());
    assertFalse(tree.get(1).get("enabled").asBoolean());
  }

  /** 根成员位置不授予资源操作，部门账号即使拥有对应API也不满足全局范围。 */
  @Test
  @DisplayName("TC-R19 资源读写同时要求实际权限与共同根")
  void R19_RequiresActualPermissionAndGlobalScope() throws Exception {
    account("t07-personnel", rootId, List.of(permissionIds.get("rbac.users.read")));
    account(
        "t07-local",
        childId,
        List.of(
            permissionIds.get("rbac.systems.read"),
            permissionIds.get("rbac.resources.apis.write")));
    account("t07-write-only", rootId, List.of(permissionIds.get("rbac.resources.write")));
    String noResource = token("t07-personnel");
    String local = token("t07-local");
    String writeOnly = token("t07-write-only");
    long target = permissionIds.get("rbac.logs.read");
    assertError(request("GET", SYSTEMS, noResource, null), 403, "PERMISSION_DENIED");
    assertError(
        request("PATCH", PERMISSIONS + "/" + target, noResource, Map.of("enabled", false)),
        403,
        "PERMISSION_DENIED");
    assertError(request("GET", SYSTEMS, local, null), 403, "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", mapping(target), local, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(request("GET", SYSTEMS, null, null), 401, "AUTHENTICATION_REQUIRED");
    assertError(request("GET", SYSTEMS, writeOnly, null), 403, "PERMISSION_DENIED");
    data(request("PATCH", PERMISSIONS + "/" + target, writeOnly, Map.of("enabled", false)));
  }

  /** 关联输入、树规则和只读字段错误必须整体拒绝，不静默去重或转换。 */
  @Test
  @DisplayName("TC-R19 严格请求类型、树循环按钮子节点及不存在目标")
  void R19_RejectsInvalidInputAndTrees() throws Exception {
    String token = token("t07-admin");
    long target = permissionIds.get("rbac.logs.read");
    long api = apiIds.get(new RbacCatalog.Route("GET", LOGS));
    for (Object invalid :
        List.of(
            Map.of(),
            Map.of("ids", List.of(api, api)),
            Map.of("ids", List.of(0)),
            Map.of("ids", List.of(9007199254740992L)),
            Map.of("ids", List.of("1")),
            Map.of("ids", List.of(1.2)),
            Map.of("ids", List.of(999999999L)),
            Map.of("ids", "not-array"))) {
      assertError(request("PUT", mapping(target), token, invalid), 400, "INVALID_ARGUMENT");
    }
    for (Object invalid :
        List.of(
            Map.of(),
            Map.of("name", "readonly"),
            Map.of("enabled", "false"),
            Map.of("parentId", target),
            Map.of("parentId", target + 0.5),
            Map.of("type", "OTHER"),
            Map.of("parentId", 999999999L),
            Map.of("parentIdPresent", true))) {
      assertError(
          request("PATCH", PERMISSIONS + "/" + target, token, invalid), 400, "INVALID_ARGUMENT");
    }
    Map<String, Object> nullEnabled = new HashMap<>();
    nullEnabled.put("enabled", null);
    assertError(
        request("PATCH", PERMISSIONS + "/" + target, token, nullEnabled), 400, "INVALID_ARGUMENT");
    long menu = permissionIds.get("rbac.workspace");
    assertError(
        request("PATCH", PERMISSIONS + "/" + menu, token, Map.of("parentId", target)),
        400,
        "INVALID_ARGUMENT");
    assertError(
        request("PATCH", PERMISSIONS + "/" + menu, token, Map.of("type", "BUTTON")),
        400,
        "INVALID_ARGUMENT");
    long childMenu = extraPermission("t07-menu", PermissionType.MENU, List.of());
    data(request("PATCH", PERMISSIONS + "/" + childMenu, token, Map.of("parentId", menu)));
    assertError(
        request("PATCH", PERMISSIONS + "/" + menu, token, Map.of("parentId", childMenu)),
        400,
        "INVALID_ARGUMENT");
    for (String path : List.of(mapping(999999999L), PERMISSIONS + "/999999999")) {
      assertError(
          request(
              path.endsWith("/apis") ? "GET" : "PATCH",
              path,
              token,
              path.endsWith("/apis") ? null : Map.of("enabled", false)),
          404,
          "RESOURCE_NOT_FOUND");
    }
    assertError(
        request("PATCH", APIS + "/999999999", token, Map.of("enabled", false)),
        404,
        "RESOURCE_NOT_FOUND");
    assertEquals(List.of(api), savedApiIds(target));
  }

  /** 数字枚举及空字符串的隐式转换应在API解析阶段拒绝。 */
  @Test
  @DisplayName("TC-R19 数字枚举及空字符串不得转换为合法PATCH字段")
  void R19_RejectsCoercedPatchTypes() throws Exception {
    String token = token("t07-admin");
    long id = permissionIds.get("rbac.logs.read");
    for (Object value :
        List.of(
            Map.of("type", 0), Map.of("parentId", ""), Map.of("enabled", 1), Map.of("type", ""))) {
      assertError(request("PATCH", PERMISSIONS + "/" + id, token, value), 400, "INVALID_ARGUMENT");
    }
    for (String path :
        List.of(
            APIS + "?page=-1",
            APIS + "?size=101",
            APIS + "?q=" + "x".repeat(101),
            TREE + "?systemId=0",
            mapping(0),
            mapping(9007199254740992L),
            PERMISSIONS + "/1.5/apis")) {
      assertError(request("GET", path, token, null), 400, "INVALID_ARGUMENT");
    }
    for (Object value :
        List.of(
            Map.of(),
            Map.of("enabled", "true"),
            Map.of("method", "DELETE"),
            Map.of("enabled", false, "path", "/new"))) {
      assertError(
          request(
              "PATCH", APIS + "/" + apiIds.get(new RbacCatalog.Route("GET", LOGS)), token, value),
          400,
          "INVALID_ARGUMENT");
    }
    assertError(
        request("PUT", mapping(999999999L), token, Map.of("ids", List.of())),
        404,
        "RESOURCE_NOT_FOUND");
    Map<String, Object> nullIds = new HashMap<>();
    nullIds.put("ids", null);
    assertError(request("PUT", mapping(id), token, nullIds), 400, "INVALID_ARGUMENT");
    assertError(
        request("PUT", mapping(id), token, Map.of("ids", Arrays.asList(1L, null))),
        400,
        "INVALID_ARGUMENT");
  }

  /** 拒绝顺序必须先校验可信身份、实际权限及全局范围，再解析业务输入。 */
  @Test
  @DisplayName("TC-R19 无权及越界请求不能因非法输入先获得400")
  void R19_ChecksAccessBeforeInvalidInput() throws Exception {
    long target = permissionIds.get("rbac.logs.read");
    assertError(
        request("PATCH", PERMISSIONS + "/" + target, null, Map.of()),
        401,
        "AUTHENTICATION_REQUIRED");
    account("t07-no-resources", rootId, List.of(permissionIds.get("rbac.users.read")));
    String noAccess = token("t07-no-resources");
    assertError(
        request("PUT", mapping(target), noAccess, Map.of("ids", List.of(1L, 1L))),
        403,
        "PERMISSION_DENIED");
    assertError(
        request("PATCH", PERMISSIONS + "/0", noAccess, Map.of("name", "readonly")),
        403,
        "PERMISSION_DENIED");
    account("t07-local-invalid", childId, List.of(permissionIds.get("rbac.resources.write")));
    assertError(
        request("PATCH", PERMISSIONS + "/" + target, token("t07-local-invalid"), Map.of()),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    long[] foreign =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  ApplicationSystemEntity system =
                      systems.save(new ApplicationSystemEntity("t07-invalid-target", "外系统"));
                  PermissionEntity permission =
                      permissions.save(
                          new PermissionEntity(system, "foreign", "外系统权限", PermissionType.MENU));
                  ApiResourceEntity api = apis.save(new ApiResourceEntity(system, "GET", USERS));
                  return new long[] {permission.getId(), api.getId()};
                });
    String admin = token("t07-admin");
    ResponseEntity<String> denied =
        request("PATCH", PERMISSIONS + "/" + foreign[0], admin, Map.of("name", "readonly"));
    assertError(denied, 400, "INVALID_ARGUMENT");
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_id=?",
            Integer.class,
            denied.getHeaders().getFirst("X-Request-Id")));
    assertError(
        request("PATCH", APIS + "/" + foreign[1], admin, Map.of()), 400, "INVALID_ARGUMENT");
  }

  /** 预检和 MVC 绑定使用同一种数字解释，空白不改变该应用的范围判定。 */
  @Test
  @DisplayName("TC-R19 正常绑定的目标应用须先于非法分页核对范围")
  void R19_MatchesMvcNumberBindingForTargetScope() throws Exception {
    String token = token("t07-admin");
    assertError(
        request("GET", APIS + "?systemId=%20999999999%20&size=0", token, null),
        403,
        "MANAGEMENT_SCOPE_DENIED");
  }
}
