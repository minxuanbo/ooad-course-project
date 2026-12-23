package com.municipal.rbaccore.r22;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 核对登录资格、菜单基础读取和独立操作的实际 HTTP 权限。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R22PermissionNavigationHttpTest extends ManagementHttpFixture {
  private static final String ROLE_PERMISSIONS = "/api/roles/%d/permissions";
  private static final String PERMISSION_APIS = PERMISSION_ITEM + "%d/apis";
  private static final String LOG_DETAIL = LOGS + "/%s";
  private static final String LOGIN_CODE = "rbac.login";
  private static final String PERSONNEL_MENU = "rbac.workspace";
  private static final String DEPARTMENTS = "/api/departments";
  private static final String PERMISSION_TREE = "/api/permissions/tree";

  /** 同名读取项只有在父菜单有效、按钮类型正确且 API 全部属于菜单时才能随菜单授权。 */
  @Test
  @DisplayName("TC-R22 父菜单停用、非按钮、空映射和非 GET 映射均不属于默认读取")
  void R22_rejectsInconsistentMenuReadMetadata() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    long menu = permissionId(PERSONNEL_MENU);
    long read = permissionId("rbac.users.read");
    List<Long> apis = jdbc.queryForList(
        "SELECT api_id FROM permission_apis WHERE permission_id=?", Long.class, read);
    assertFalse(apis.isEmpty());
    try {
      jdbc.update("UPDATE permissions SET enabled=0 WHERE id=?", menu);
      assertSeparate(admin, read);
      jdbc.update("UPDATE permissions SET enabled=1 WHERE id=?", menu);
      jdbc.update("UPDATE permissions SET type='API' WHERE id=?", read);
      assertSeparate(admin, read);
      jdbc.update("UPDATE permissions SET type='BUTTON' WHERE id=?", read);
      jdbc.update("DELETE FROM permission_apis WHERE permission_id=?", read);
      assertSeparate(admin, read);
      jdbc.update("INSERT INTO permission_apis(permission_id,api_id) "
          + "SELECT ?,id FROM api_resources WHERE http_method='POST' AND system_id="
          + "(SELECT system_id FROM permissions WHERE id=?) LIMIT 1", read, read);
      assertSeparate(admin, read);
    } finally {
      jdbc.update("UPDATE permissions SET enabled=1 WHERE id=?", menu);
      jdbc.update("UPDATE permissions SET type='BUTTON' WHERE id=?", read);
      jdbc.update("DELETE FROM permission_apis WHERE permission_id=?", read);
      for (Long api : apis) {
        jdbc.update("INSERT INTO permission_apis(permission_id,api_id) VALUES(?,?)", read, api);
      }
    }
  }

  /** 按实际子项标识检查明确的布尔值，缺失字段不能算通过。 */
  private void assertSeparate(String admin, long id) throws Exception {
    JsonNode item = success(request("GET", PERMISSION_TREE, admin, null)).valueStream()
        .filter(node -> PERSONNEL_MENU.equals(node.path("code").asText()))
        .flatMap(node -> node.path("children").valueStream())
        .filter(node -> node.path("id").asLong() == id).findFirst().orElseThrow();
    assertEquals("false", item.path("includedInMenu").asText());
  }

  /** 首次目录的登录资格与七个页面菜单保持同级。 */
  @Test
  @DisplayName("TC-R22-A 新建 RBAC 权限树的登录资格独立于七个菜单")
  void R22_SeededRbacTreeHasSiblingLoginAndMenus() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    JsonNode roots = success(request("GET", PERMISSION_TREE, admin, null));
    assertEquals(8, roots.size());
    JsonNode login = roots.valueStream()
        .filter(node -> LOGIN_CODE.equals(node.path("code").asText()))
        .findFirst()
        .orElseThrow();
    assertEquals(LOGIN_CODE, login.get("code").asText());
    assertEquals("MENU", login.get("type").asText());
    assertTrue(login.path("login").booleanValue());
    assertTrue(login.path("parentId").isNull());
    assertEquals(0, login.path("children").size());
    Set<String> menus = new HashSet<>();
    Set<String> menuReads = new HashSet<>();
    roots.valueStream()
        .filter(menu -> !menu.path("login").asBoolean())
        .forEach(
            menu -> {
              assertTrue(menus.add(menu.get("code").asText()));
              assertEquals("MENU", menu.get("type").asText());
              assertTrue(menu.path("parentId").isNull());
              assertTrue(menu.path("login").isBoolean());
              assertFalse(menu.get("login").booleanValue());
              menu.get("children")
                  .forEach(
                      button -> {
                        assertTrue(button.path("login").isBoolean());
                        assertFalse(button.get("login").booleanValue());
                        assertTrue(button.path("includedInMenu").isBoolean());
                        if (button.get("includedInMenu").booleanValue()) {
                          menuReads.add(button.get("code").asText());
                        }
                      });
            });
    assertEquals(
        Set.of(
            "rbac.systems.menu",
            PERSONNEL_MENU,
            "rbac.roles.menu",
            "rbac.roles.constraints.menu",
            "rbac.resources.menu",
            "rbac.logs.menu",
            "rbac.departments.menu"),
        menus);
    assertEquals(
        Set.of(
            "rbac.roles.permissions.read",
            "rbac.roles.constraints.read",
            "rbac.resources.apis.read",
            "rbac.logs.detail.read",
            "rbac.departments.read",
            "rbac.departments.tree.read",
            "rbac.users.read",
            "rbac.systems.read",
            "rbac.systems.page.read",
            "rbac.resources.read",
            "rbac.apis.read",
            "rbac.roles.read",
            "rbac.logs.read"),
        menuReads);
  }

  /** 角色、资源、日志各自的详情随菜单读取，写入仍需独立授权。 */
  @Test
  @DisplayName("TC-R22 只授菜单可查角色权限、映射及日志详情，不能改配置")
  void R22_DetailReadsFollowMenu() throws Exception {
    String role = "r28-details";
    long roleId = createRole(role, LOGIN_CODE);
    long userId = fixture("r28-details", "19932000003", role, PASSWORD);
    try {
      String bearer = token("r28-details", PASSWORD);
      String rolePath = ROLE_PERMISSIONS.formatted(roleId);
      String mappingPath = PERMISSION_APIS.formatted(permissionId(PERSONNEL_MENU));
      deny(request("GET", rolePath, bearer, null), "PERMISSION_DENIED");
      grant(roleId, "rbac.roles.menu");
      success(request("GET", rolePath, bearer, null));
      deny(request("PUT", rolePath, bearer, Map.of("ids", List.of())), "PERMISSION_DENIED");
      grant(roleId, "rbac.resources.menu");
      success(request("GET", mappingPath, bearer, null));
      deny(request("PUT", mappingPath, bearer, Map.of("ids", List.of())), "PERMISSION_DENIED");
      grant(roleId, "rbac.logs.menu");
      JsonNode logs = success(request("GET", LOGS, bearer, null));
      String detail = LOG_DETAIL.formatted(logs.at("/items/0/id").asText());
      success(request("GET", detail, bearer, null));
      revoke(roleId, "rbac.logs.menu");
      deny(request("GET", detail, bearer, null), "PERMISSION_DENIED");
    } finally {
      removeFixture(userId);
      removeRole(roleId);
    }
  }

  /** 外部应用沿既有保存字段识别登录项，无配置时树节点全部标记为普通权限。 */
  @Test
  @DisplayName("TC-R22-A 外部应用的登录项由已保存编码识别")
  void R22_ApplicationTreeUsesConfiguredLogin() throws Exception {
    String code = "r28-external";
    jdbc.update("INSERT INTO systems(code,name,enabled) VALUES(?,?,1)", code, "R22 应用");
    long systemId = jdbc.queryForObject("SELECT id FROM systems WHERE code=?", Long.class, code);
    try {
      jdbc.update(
          "INSERT INTO permissions(system_id,code,name,type,enabled) VALUES"
              + "(?,'LOGIN','普通操作','BUTTON',1),(?,'portal.signin','入口','API',1)",
          systemId,
          systemId);
      String admin = token("admin", ADMIN_PASSWORD);
      String path = PERMISSION_TREE + "?systemId=" + systemId;
      JsonNode unconfigured = success(request("GET", path, admin, null));
      assertEquals(2, unconfigured.size());
      unconfigured.forEach(
          node -> {
            assertTrue(node.path("login").isBoolean());
            assertFalse(node.get("login").booleanValue());
          });

      jdbc.update(
          "INSERT INTO application_profiles(system_id,login_permission_code) VALUES(?,?)",
          systemId,
          "portal.signin");
      JsonNode configured = success(request("GET", path, admin, null));
      assertEquals(2, configured.size());
      configured.forEach(
          node ->
              assertEquals(
                  "portal.signin".equals(node.get("code").asText()),
                  node.get("login").booleanValue()));
    } finally {
      jdbc.update("DELETE FROM application_profiles WHERE system_id=?", systemId);
      jdbc.update("DELETE FROM permissions WHERE system_id=?", systemId);
      jdbc.update("DELETE FROM systems WHERE id=?", systemId);
    }
  }

  /** 真实登录后逐请求读取当前映射，菜单的父子关系不授予子操作。 */
  @Test
  @DisplayName("TC-R22-B 人员与部门菜单覆盖各自基础读取，登录资格和写操作独立")
  void R22_MenuGrantsOnlyPageReads() throws Exception {
    String username = "r28-navigation-user";
    String roleCode = "r28-navigation-role";
    long roleId = createRole(roleCode, LOGIN_CODE);
    long userId = fixture(username, "19932000001", roleCode, PASSWORD);
    try {
      long managedDepartmentId =
          jdbc.queryForObject(
              "SELECT department_id FROM users WHERE id=?", Long.class, departmentManagerId);
      assertNotEquals(rootId, managedDepartmentId);
      jdbc.update("UPDATE users SET department_id=? WHERE id=?", managedDepartmentId, userId);
      fixtureData().person(userId);
      String bearer = token(username, PASSWORD);
      success(request("GET", ME, bearer, null));
      deny(request("GET", USERS, bearer, null), "PERMISSION_DENIED");
      deny(request("GET", TREE, bearer, null), "PERMISSION_DENIED");
      deny(request("GET", DEPARTMENTS, bearer, null), "PERMISSION_DENIED");

      grant(roleId, PERSONNEL_MENU);
      JsonNode people = success(request("GET", USERS + "?q=admin", bearer, null));
      assertTrue(
          people
              .get("items")
              .valueStream()
              .anyMatch(person -> "admin".equals(person.get("username").asText())));
      JsonNode departments = success(request("GET", TREE, bearer, null));
      assertTrue(departments.valueStream().anyMatch(node -> node.get("id").longValue() == rootId));
      deny(request("GET", DEPARTMENTS, bearer, null), "PERMISSION_DENIED");
      deny(
          request(
              "PUT",
              USERS + "/" + departmentManagerId + "/roles",
              bearer,
              Map.of("ids", List.of())),
          "PERMISSION_DENIED");
      deny(
          request(
              "PATCH",
              USERS + "/" + departmentManagerId + "/status",
              bearer,
              Map.of("enabled", false)),
          "PERMISSION_DENIED");

      grant(roleId, "rbac.departments.menu");
      success(request("GET", DEPARTMENTS, bearer, null));
      deny(request("POST", DEPARTMENTS, bearer, Map.of()), "PERMISSION_DENIED");
      deny(request("PATCH", DEPARTMENTS + "/" + rootId, bearer, Map.of()), "PERMISSION_DENIED");
      deny(request("DELETE", DEPARTMENTS + "/" + rootId, bearer, null), "PERMISSION_DENIED");

      revoke(roleId, PERSONNEL_MENU);
      grant(roleId, "rbac.users.read");
      success(request("GET", USERS, bearer, null));
      deny(request("GET", TREE, bearer, null), "PERMISSION_DENIED");
      revoke(roleId, "rbac.users.read");
      grant(roleId, "rbac.departments.tree.read");
      success(request("GET", TREE, bearer, null));
      deny(request("GET", USERS, bearer, null), "PERMISSION_DENIED");

      grant(roleId, PERSONNEL_MENU);
      revoke(roleId, LOGIN_CODE);
      ResponseEntity<String> rejected =
          request("POST", LOGIN, null, Map.of("account", username, "password", PASSWORD));
      assertEquals(403, rejected.getStatusCode().value());
    } finally {
      removeFixture(userId);
      removeRole(roleId);
    }
  }

  /** 具备角色操作权限的负责人仍不能在子树之外查询候选或变更分配。 */
  @Test
  @DisplayName("TC-R22-C 按钮授权保留人员角色操作的管理范围边界")
  void R22_PersonnelRoleGrantsStillRequireManagementScope() throws Exception {
    long outsideId =
        jdbc.queryForObject(
            "WITH RECURSIVE managed(id) AS (SELECT department_id FROM users WHERE id=? UNION ALL"
                + " SELECT child.id FROM departments child JOIN managed ON"
                + " child.parent_id=managed.id) SELECT u.id FROM users u JOIN user_roles ur ON"
                + " ur.user_id=u.id JOIN roles r ON r.id=ur.role_id WHERE r.code='employee' AND"
                + " u.enabled=1 AND u.department_id NOT IN (SELECT id FROM managed) ORDER BY u.id"
                + " LIMIT 1",
            Long.class,
            departmentManagerId);
    String userRoles = USERS + "/" + outsideId + "/roles";
    String candidates = USERS + "/" + outsideId + "/assignable-roles";
    List<Long> before =
        jdbc.queryForList(
            "SELECT role_id FROM user_roles WHERE user_id=? ORDER BY role_id",
            Long.class,
            outsideId);
    String manager = token(departmentManager, PASSWORD);
    success(request("GET", userRoles, manager, null));
    deny(request("GET", candidates, manager, null), "MANAGEMENT_SCOPE_DENIED");
    deny(request("PUT", userRoles, manager, Map.of("ids", List.of())), "MANAGEMENT_SCOPE_DENIED");
    assertEquals(
        before,
        jdbc.queryForList(
            "SELECT role_id FROM user_roles WHERE user_id=? ORDER BY role_id",
            Long.class,
            outsideId));
  }

  /** 既有回执可以重用，历史登录按钮、页面映射和角色不会被重新种植。 */
  @Test
  @DisplayName("TC-R22-A 兼容旧目录结构和已有首次授权回执")
  void R22_ExistingReceiptPreservesLegacyCatalog() throws Exception {
    long loginId = permissionId(LOGIN_CODE);
    long personnelMenuId = permissionId(PERSONNEL_MENU);
    long treeApiId =
        jdbc.queryForObject(
            "SELECT id FROM api_resources WHERE http_method='GET' AND path_template=?",
            Long.class,
            TREE);
    List<Long> menuIds =
        jdbc.queryForList(
            "SELECT id FROM permissions WHERE type='MENU' AND id<>? ORDER BY id", Long.class, loginId);
    List<Long> originalLoginChildren =
        jdbc.queryForList(
            "SELECT id FROM permissions WHERE parent_id=?", Long.class, loginId);
    String loginType =
        jdbc.queryForObject("SELECT type FROM permissions WHERE id=?", String.class, loginId);
    String mapping = " FROM permission_apis WHERE permission_id=? AND api_id=?";
    int mapped =
        jdbc.queryForObject("SELECT count(*)" + mapping, Integer.class, personnelMenuId, treeApiId);
    try {
      menuIds.forEach(
          menuId -> jdbc.update("UPDATE permissions SET parent_id=? WHERE id=?", loginId, menuId));
      jdbc.update("UPDATE permissions SET type='BUTTON' WHERE id=?", loginId);
      jdbc.update("DELETE" + mapping, personnelMenuId, treeApiId);
      assertTrue(bootstrap.initialize(TestProjectPaths.sources()).alreadyInitialized());
      assertEquals(
          menuIds.size(),
          jdbc.queryForObject(
              "SELECT count(*) FROM permissions WHERE parent_id=?", Integer.class, loginId));
      assertEquals(
          0,
          jdbc.queryForObject(
              "SELECT count(*)" + mapping, Integer.class, personnelMenuId, treeApiId));
      JsonNode roots =
          success(request("GET", PERMISSION_TREE, token("admin", ADMIN_PASSWORD), null));
      assertEquals(1, roots.size());
      JsonNode login =
          roots
              .valueStream()
              .filter(node -> LOGIN_CODE.equals(node.get("code").asText()))
              .findFirst()
              .orElseThrow();
      assertEquals("BUTTON", login.get("type").asText());
      assertTrue(login.path("login").booleanValue());
      JsonNode legacyTreeRead =
          login.path("children").valueStream()
              .filter(node -> PERSONNEL_MENU.equals(node.path("code").asText()))
              .flatMap(node -> node.path("children").valueStream())
              .filter(child -> "rbac.departments.tree.read".equals(child.path("code").asText()))
              .findFirst()
              .orElseThrow();
      assertTrue(legacyTreeRead.path("includedInMenu").isBoolean());
      assertFalse(legacyTreeRead.get("includedInMenu").booleanValue());
    } finally {
      jdbc.update("UPDATE permissions SET type=? WHERE id=?", loginType, loginId);
      menuIds.forEach(
          menuId ->
              jdbc.update(
                  "UPDATE permissions SET parent_id=? WHERE id=?",
                  originalLoginChildren.contains(menuId) ? loginId : null,
                  menuId));
      if (mapped == 1) {
        jdbc.update(
            "INSERT IGNORE INTO permission_apis(permission_id,api_id) VALUES(?,?)",
            personnelMenuId,
            treeApiId);
      }
    }
  }

  /** 直接注入夹具授权，只使用真实 HTTP 入口判断行为。 */
  private void grant(long roleId, String code) {
    jdbc.update(
        "INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)",
        roleId,
        permissionId(code));
    fixtureData().rolePermissions(roleId);
  }

  /** 撤销单一夹具关联，用原令牌检查当前权限。 */
  private void revoke(long roleId, String code) {
    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        roleId,
        permissionId(code));
    fixtureData().rolePermissions(roleId);
  }

  /** 定位首次目录中的稳定编码。 */
  private long permissionId(String code) {
    return jdbc.queryForObject("SELECT id FROM permissions WHERE code=?", Long.class, code);
  }

  /** 校验成功状态后读取实际响应数据。 */
  private JsonNode success(ResponseEntity<String> response) throws Exception {
    assertEquals(200, response.getStatusCode().value(), response::getBody);
    return body(response).get("data");
  }

  /** 区分实际授权拒绝和数据校验失败。 */
  private void deny(ResponseEntity<String> response, String code) throws Exception {
    assertEquals(403, response.getStatusCode().value(), response::getBody);
    assertEquals(code, body(response).get("code").asText());
  }
}
