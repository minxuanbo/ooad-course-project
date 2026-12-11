package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.ManagementContractFixture;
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

/** 在隔离MySQL测试库准备应用管理与授权查询的真实HTTP夹具。 */
public abstract class ApplicationManagementContractFixture {
  protected static final String SYSTEMS = "/api/systems";
  private static final String LOGIN = "/api/auth/login";
  protected static final String ME = "/api/me";
  protected static final String MY_PERMISSIONS = "/api/me/permissions";
  protected static final String USERS = "/api/users";
  @Autowired
  protected PersonnelProtection fixtureProtection;

  /** 以当前测试上下文的技术配置准备合法的虚构数据变更。 */
  protected ProtectedFixtureData fixtureData() {
    return new ProtectedFixtureData(jdbc, fixtureProtection);
  }

  @Autowired
  private TestRestTemplate http;
  @Autowired
  protected JdbcTemplate jdbc;
  @Autowired
  private PasswordEncoder encoder;

  /** 测试专库内每项独立重建，避免上项授权污染下一项。 */
  @BeforeEach
  protected void prepare() {
    ManagementContractFixture.prepare(jdbc, encoder, fixtureProtection);
  }

  /** 使用真实账号口令建立测试会话。 */
  protected String token(int id) {
    ResponseEntity<JsonNode> response =
        call(
            HttpMethod.POST,
            LOGIN,
            "",
            Map.of("account", "stage4-" + id, "password", ManagementContractFixture.PASSWORD));
    assertEquals(200, response.getStatusCode().value(), String.valueOf(response.getBody()));
    return response.getBody().path("data").path("token").asText();
  }

  /** 统一HTTP信封，断言服务端实际返回而非直调业务方法。 */
  protected ResponseEntity<JsonNode> call(HttpMethod method, String path, String token, Object body) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (!token.isEmpty()) headers.setBearerAuth(token);
    return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
  }
}
