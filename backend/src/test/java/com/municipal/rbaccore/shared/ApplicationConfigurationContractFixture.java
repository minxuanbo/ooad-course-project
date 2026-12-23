package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationUseCase;
import com.municipal.rbaccore.shared.ManagementContractFixture;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 在隔离MySQL测试库准备停用应用、计划构造与真实HTTP夹具。 */
public abstract class ApplicationConfigurationContractFixture {
  protected static final String LOGIN = "/api/auth/login";
  protected static final String CONFIGURATION_ROOT = "/api/systems/2/configuration";
  protected static final String SAVE_CONFIGURATION = CONFIGURATION_ROOT + "/save";
  protected static final String IMPORT_OPENAPI = CONFIGURATION_ROOT + "/import";
  protected static final String EXTERNAL_LOGIN = "/auth/login";
  @Autowired
  protected PersonnelProtection fixtureProtection;

  /** 以当前测试上下文的技术配置准备合法的虚构数据变更。 */
  protected ProtectedFixtureData fixtureData() {
    return new ProtectedFixtureData(jdbc, fixtureProtection);
  }

  @Autowired
  protected TestRestTemplate http;
  @Autowired
  protected JdbcTemplate jdbc;
  @Autowired
  private PasswordEncoder encoder;
  @Autowired
  protected com.fasterxml.jackson.databind.ObjectMapper mapper;
  @Autowired
  protected ApplicationConfigurationUseCase service;

  /** 每项重建隔离夹具，应用配置页不得修改本人的人员角色集合。 */
  @BeforeEach
  protected void prepare() {
    ManagementContractFixture.prepare(jdbc, encoder, fixtureProtection);
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=2");
    jdbc.update("INSERT INTO permissions(system_id,code,name,type,enabled)"
        + " VALUES(2,'LOGIN','登录应用','MENU',1)");
    jdbc.update("INSERT INTO application_profiles(system_id,entry_url,login_permission_code)"
        + " VALUES(2,'https://documents.example','LOGIN')");
  }

  /** 深复制让各项变更只影响本项草稿，不污染合法基线。 */
  @SuppressWarnings("unchecked")
  protected Map<String, Object> mutable(Map<String, Object> value) {
    return mapper.convertValue(value, LinkedHashMap.class);
  }

  /** 输入已在本测试构造为列表，转换只是便于表达业务变更。 */
  @SuppressWarnings("unchecked")
  protected List<Map<String, Object>> rows(Map<String, Object> value, String key) {
    return (List<Map<String, Object>>) value.get(key);
  }

  /** 最小合法草稿保留已有权限，新登录项不隐式取得业务接口。 */
  protected Map<String, Object> plan(String admin) {
    JsonNode snapshot = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan");
    Map<String, Object> plan = new LinkedHashMap<>();
    plan.put("baseFingerprint", snapshot.path("baseFingerprint").asText());
    plan.put("entryUrl", "https://documents.example");
    plan.put("loginPermissionCode", "LOGIN");
    plan.put("apis", List.of(Map.of("method", "GET", "path", "/documents", "enabled", true)));
    List<Map<String, Object>> permissions = new ArrayList<>();
    permissions.add(permission("sensitive", "原业务操作", "BUTTON", null, List.of()));
    permissions.add(permission("LOGIN", "登录应用", "MENU", null, List.of()));
    permissions.add(permission("DOC_MENU", "文档管理", "MENU", null, List.of()));
    permissions.add(permission("DOC_READ", "读取文档", "API", "DOC_MENU", List.of("GET /documents")));
    plan.put("permissions", permissions);
    plan.put(
        "roleGrants",
        List.of(
            Map.of(
                "roleId",
                3,
                "permissionCodes",
                List.of("sensitive", "LOGIN", "DOC_MENU", "DOC_READ"))));
    return plan;
  }

  /** 明确表达可空父级，避免Map.of不接受null造成伪RED。 */
  protected Map<String, Object> permission(
      String code, String name, String type, String parent, List<String> apis) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("code", code);
    result.put("name", name);
    result.put("type", type);
    result.put("parentCode", parent);
    result.put("enabled", true);
    result.put("apiKeys", apis);
    return result;
  }

  /** HTTP只携带本项虚构账号口令，响应或失败信息不打印JWT。 */
  protected String token() {
    return token(1);
  }

  /** 为当前测试建立管理受众会话。 */
  protected String token(int id) {
    return call(
            HttpMethod.POST,
            LOGIN,
            "",
            Map.of("account", "stage4-" + id, "password", ManagementContractFixture.PASSWORD),
            200)
        .path("data")
        .path("token")
        .asText();
  }

  /** 真实HTTP状态和稳定错误码参与断言，不把测试令牌写入错误信息。 */
  protected JsonNode call(HttpMethod method, String path, String token, Object body, int expected) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (!token.isEmpty()) headers.setBearerAuth(token);
    ResponseEntity<JsonNode> response =
        http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    assertEquals(
        expected,
        response.getStatusCode().value(),
        () ->
            path
                + " code="
                + (response.getBody() == null ? "" : response.getBody().path("code").asText()));
    return response.getBody();
  }
}
