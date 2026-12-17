package com.municipal.rbaccore.r23;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import jakarta.persistence.EntityManagerFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证外部操作按当前应用的实际方法、路径与授权门禁判定。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R23ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  private static final String INVALID_OPERATION_AUTHORITY = "/auth/api-permissions/invalid operation";

  @Autowired
  private EntityManagerFactory entityManagerFactory;

  private static final String AUTHORITIES = "/auth/api-permissions";

  /** 只返回后端短码，排除菜单、角色、登录资格和旧操作名。 */
  @Test
  @DisplayName("TC-R23 全局 API 短码按受众和当前授权返回，支持空集合与原令牌撤权")
  void R23_AuthoritiesFollowCurrentGrants() {
    request(AUTHORITIES, HttpMethod.GET, null, null, 401);
    String admin = adminLogin();
    request(AUTHORITIES, HttpMethod.GET, admin, null, 401);
    String token = courseLogin();
    assertAuthorities(token, List.of("TC", "TCM", "TD", "TE"));
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=104");
    assertAuthorities(token, List.of("TC", "TD", "TE"));
    jdbc.update(
        "UPDATE api_operations SET operation_id='TE',requires_permission=0"
            + " WHERE system_id=2 AND operation_id='createTerm'");
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=104");
    assertAuthorities(token, List.of("TC", "TD"));
    request(ROLE_PERMISSIONS, HttpMethod.PUT, admin, Map.of("ids", List.of(100L)), 200);
    assertAuthorities(token, List.of());
    request(ROLE_PERMISSIONS, HttpMethod.PUT, admin, Map.of("ids", List.of(100L, 103L)), 200);
    assertAuthorities(token, List.of("TC"));
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=2");
    request(AUTHORITIES, HttpMethod.GET, token, null, 403);
  }

  /** 单项查询对已登记但当前无授权的短码返回否，并保留课程客户端要求的回显。 */
  private void assertAuthorities(String token, List<String> expected) {
    JsonNode result = request(AUTHORITIES, HttpMethod.GET, token, null, 200);
    assertEquals(1, result.size());
    assertTrue(result.path("operationIds").isArray());
    assertEquals(expected, result.path("operationIds").valueStream().map(JsonNode::asText).toList());
    for (String code : List.of("TC", "TCM", "TD", "TE")) {
      JsonNode check = request(AUTHORITIES + "/" + code, HttpMethod.GET, token, null, 200);
      assertEquals(code, check.path("operationId").asText());
      assertTrue(check.path("allowed").isBoolean());
      assertEquals(expected.contains(code), check.path("allowed").asBoolean());
    }
  }

  /** 同一个操作判定应复用本次取得的组织授权事实。 */
  @Test
  @DisplayName("TC-R23 外部操作每次请求只查询一次人员所属组织祖先")
  void R23_OperationReadsAuthorizationFactsOnce() {
    String token = courseLogin();
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    boolean previouslyEnabled = statistics.isStatisticsEnabled();
    statistics.setStatisticsEnabled(true);
    statistics.clear();
    try {
      assertTrue(request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
      long ancestorQueries =
          Arrays.stream(statistics.getQueries())
              .filter(query -> query.startsWith("with recursive ancestors"))
              .mapToLong(query -> statistics.getQueryStatistics(query).getExecutionCount())
              .sum();
      assertEquals(1L, ancestorQueries);
    } finally {
      statistics.setStatisticsEnabled(previouslyEnabled);
    }
  }

  /** 不能用同一短码把已停用的一条路由重新放行；菜单检查也必须读取当前值。 */
  @Test
  @DisplayName("TC-R23 多路由短码要求全部映射有效，菜单撤回即时生效")
  void R23_CoarseAuthorityFailsClosed() {
    String course = courseLogin();
    assertEquals(
        2,
        request(ME, HttpMethod.GET, course, null, 200).path("permissionApis").path("TCM").size());
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=104");
    assertFalse(
        request(ME, HttpMethod.GET, course, null, 200)
            .path("permissions")
            .toString()
            .contains("\"TCM\""));
    jdbc.update("DELETE FROM permission_apis WHERE permission_id=103");
    assertFalse(
        request(ME, HttpMethod.GET, course, null, 200)
            .path("permissions")
            .toString()
            .contains("\"TC\""));
    assertTrue(request(CHECK, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
    request(PERMISSION_STATE, HttpMethod.PATCH, adminLogin(), Map.of("enabled", false), 200);
    assertFalse(request(CHECK, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
  }

  /** 老师新增教师能力也保护身份查询，任一路由停用不能继续导出同一粗粒度短码。 */
  @Test
  @DisplayName("TC-R23 TEC必须同时映射新增教师和老师真实身份查询路由")
  void R23_TeacherCreateCoversItsLookupPrerequisite() {
    String token = courseLogin();
    assertTrue(
        request(ME, HttpMethod.GET, token, null, 200)
            .path("permissions")
            .toString()
            .contains("\"TEC\""));
    request(IDENTITY_API_STATE, HttpMethod.PATCH, adminLogin(), Map.of("enabled", false), 200);
    assertFalse(
        request(ME, HttpMethod.GET, token, null, 200)
            .path("permissions")
            .toString()
            .contains("\"TEC\""));
  }

  /** 全局API判定按配置路由读取当前映射，不把对象权限合并进统一身份。 */
  @Test
  @DisplayName("TC-R23 operationId按应用解析，API停用与映射撤回立即影响allowed")
  void R23_ApiAuthorityUsesCurrentMapping() {
    String token = courseLogin();
    JsonNode result = request(API_AUTHORITY, HttpMethod.GET, token, null, 200);
    assertEquals("createTerm", result.path("operationId").asText());
    assertTrue(result.path("allowed").asBoolean());
    assertEquals(2, result.size());
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=100");
    assertFalse(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE api_resources SET enabled=1 WHERE id=100");
    jdbc.update("DELETE FROM permission_apis WHERE api_id=100");
    assertFalse(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    assertEquals(
        "API_OPERATION_NOT_FOUND",
        request("/auth/api-permissions/missingOperation", HttpMethod.GET, token, null, 404)
            .path("code")
            .asText());
    assertEquals(
        "INVALID_ARGUMENT",
        request(INVALID_OPERATION_AUTHORITY, HttpMethod.GET, token, null, 400).path("code").asText());
    assertTrue(
        request("/auth/api-permissions/objectOperation", HttpMethod.GET, token, null, 200)
            .path("allowed")
            .asBoolean());
  }

  /** 同名操作和同路径不能代替当前应用的实际 HTTP 方法及模板关联。 */
  @Test
  @DisplayName("TC-R23 门禁拒绝同一路径的异方法及另一应用的精确映射")
  void R23_OnlyMatchesApplicationMethodAndTemplate() {
    String token = courseLogin();
    assertTrue(request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE api_resources SET http_method='GET' WHERE id=100");
    assertFalse(request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());

    jdbc.update("INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
        + " VALUES(109,3,'POST','/terms',1)");
    jdbc.update("INSERT INTO permissions(id,system_id,code,name,type,enabled)"
        + " VALUES(109,3,'TC','另一应用的新增学期', 'API',1)");
    jdbc.update("INSERT INTO permission_apis(permission_id,api_id) VALUES(109,109)");
    jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(2,109)");
    fixtureData().rolePermissions(2);
    jdbc.update("INSERT INTO api_operations(system_id,operation_id,http_method,path_template,"
        + "requires_permission,permission_roles) VALUES(3,'otherApplicationOnly','POST','/terms',1,'[]')");
    assertFalse(request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    assertEquals("API_OPERATION_NOT_FOUND", request("/auth/api-permissions/otherApplicationOnly",
        HttpMethod.GET, token, null, 404).path("code").asText());
  }

  /** 混合入口的全局门禁按配置角色适用，对象关系由课程服务继续判定。 */
  @Test
  @DisplayName("TC-R23 混合对象入口的条件全局门禁取配置角色且实时读取")
  void R23_MixedOperationKeepsObjectBoundary() {
    String token = courseLogin();
    String path = "/auth/api-permissions/mixedOperation";
    assertTrue(request(path, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=104");
    assertFalse(request(path, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE roles SET code='object-actor' WHERE id=2");
    fixtureData().rolePermissions(2);
    assertTrue(request(path, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
  }
}
