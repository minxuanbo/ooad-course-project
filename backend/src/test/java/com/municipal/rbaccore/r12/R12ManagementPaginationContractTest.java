package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementContractFixture;
import com.municipal.rbaccore.shared.ProtectedFixtureData;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/** 五个管理分页入口共用同一组 HTTP 等价类。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R12ManagementPaginationContractTest {
  private static final String LOGIN = "/api/auth/login";
  private static final String USERS = "/api/users";
  private static final String ROLES = "/api/roles";
  private static final String ASSIGNABLE_ROLES = "/api/users/4/assignable-roles";
  private static final String API_RESOURCES = "/api/api-resources";
  private static final String APPLICATIONS = "/api/systems/page";
  private static final String SEARCH = "?q=page-probe";

  @Autowired
  private PersonnelProtection fixtureProtection;

  @Autowired
  private TestRestTemplate http;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private PasswordEncoder encoder;

  /** 准备可按专用关键字筛选的 21 条数据及可读全部入口的根管理员。 */
  @BeforeEach
  void prepare() {
    ManagementContractFixture.prepare(jdbc, encoder, fixtureProtection);
    ProtectedFixtureData data = new ProtectedFixtureData(jdbc, fixtureProtection);
    String hash = encoder.encode(ManagementContractFixture.PASSWORD);
    for (int i = 1; i <= 21; i++) {
      String code = i == 21 ? "page-probe-21" : String.format(Locale.ROOT, "page-probe-regular-%02d", i);
      data.user(null, code, hash, code, null, null, 2, true);
      data.role(null, code, code, "GLOBAL_CUSTOM", null, null, null);
      jdbc.update("INSERT INTO systems(code,name,enabled) VALUES(?,?,1)", code, code);
      jdbc.update(
          "INSERT INTO api_resources(system_id,http_method,path_template,enabled) VALUES(1,'GET',?,1)",
          "/" + code);
    }
  }

  /** 缺省分页、两端边界和超末页的返回值遵守同一筛选条件。 */
  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {USERS, ROLES, ASSIGNABLE_ROLES, API_RESOURCES, APPLICATIONS})
  @DisplayName("TC-R12 各管理入口返回缺省页、末页及超末页")
  void R12_ValidPagesUseSameFilteredTotal(String path) {
    HttpEntity<Void> request = authenticatedRequest();
    JsonNode first = page(path + SEARCH, request, 21, 20);
    assertEquals(0, first.path("page").asInt(-1));
    assertEquals(20, first.path("size").asInt(-1));
    assertEquals(first, page(path + SEARCH + "&page=0&size=20", request, 21, 20));
    JsonNode last = page(path + SEARCH + "&page=1", request, 21, 1);
    assertEquals(1, last.path("page").asInt(-1));
    assertEquals(20, last.path("size").asInt(-1));
    page(path + SEARCH + "&size=1", request, 21, 1);
    JsonNode all = page(path + SEARCH + "&size=100", request, 21, 21);
    assertEquals(100, all.path("size").asInt(-1));
    List<Long> pagedIds = new ArrayList<>(21);
    first.path("items").forEach(item -> pagedIds.add(item.path("id").asLong()));
    last.path("items").forEach(item -> pagedIds.add(item.path("id").asLong()));
    List<Long> completeIds = new ArrayList<>(21);
    all.path("items").forEach(item -> completeIds.add(item.path("id").asLong()));
    assertEquals(completeIds, pagedIds);
    assertEquals(pagedIds.stream().distinct().sorted().toList(), pagedIds);
    page(path + SEARCH + "&page=2", request, 21, 0);
    page(path + SEARCH + "&page=" + Integer.MAX_VALUE, request, 21, 0);
    page(path + SEARCH + "-regular", request, 20, 20);
    page(path + SEARCH + "-regular&page=1", request, 20, 0);
    page(path + SEARCH + "-21", request, 1, 1);
    page(path + SEARCH + "-missing", request, 0, 0);
  }

  /** 不合法的页码和大小使用统一输入错误响应。 */
  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {USERS, ROLES, ASSIGNABLE_ROLES, API_RESOURCES, APPLICATIONS})
  @DisplayName("TC-R12 各管理入口拒绝非法范围或格式")
  void R12_InvalidPagesReturnBadRequest(String path) {
    HttpEntity<Void> request = authenticatedRequest();
    for (String query : List.of(
        "page=-1", "page=2147483648", "page=1.5", "page=second",
        "size=0", "size=101", "size=-1", "size=1.5", "size=all", "size=2147483648")) {
      ResponseEntity<JsonNode> response =
          http.exchange(path + SEARCH + "&" + query, HttpMethod.GET, request, JsonNode.class);
      assertEquals(400, response.getStatusCode().value(), path + " " + query);
      assertEquals("INVALID_ARGUMENT", response.getBody().path("code").asText());
    }
  }

  /** 每个参数化用例使用真实身份令牌通过共同管理门禁。 */
  private HttpEntity<Void> authenticatedRequest() {
    ResponseEntity<JsonNode> login = http.postForEntity(
        LOGIN,
        Map.of("account", "stage4-1", "password", ManagementContractFixture.PASSWORD),
        JsonNode.class);
    assertEquals(200, login.getStatusCode().value());
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(login.getBody().path("data").path("token").asText());
    return new HttpEntity<>(headers);
  }

  /** 检查一页的 HTTP 状态、total 和实际条目数。 */
  private JsonNode page(String path, HttpEntity<Void> request, int total, int returned) {
    ResponseEntity<JsonNode> response = http.exchange(path, HttpMethod.GET, request, JsonNode.class);
    assertEquals(200, response.getStatusCode().value(), path);
    JsonNode page = response.getBody().path("data");
    assertEquals(total, page.path("total").asInt(-1), path);
    assertTrue(page.path("items").isArray(), path);
    assertEquals(returned, page.path("items").size(), path);
    return page;
  }
}
