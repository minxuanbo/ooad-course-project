package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.department.DepartmentUseCase;
import com.municipal.rbaccore.service.port.identity.IdentityDirectoryGateway;
import com.municipal.rbaccore.service.port.user.UserQueryUseCase;
import com.municipal.rbaccore.shared.ManagementContractFixture;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

/** 组织管理 HTTP 测试共用的真实 MySQL 夹具与客户端。 */
public abstract class OrganizationManagementHttpFixture extends MongoAuditFixture {
  protected static final String OVERVIEW = "/api/overview";
  protected static final String ME = "/api/me";
  protected static final String MY_PERMISSIONS = "/api/me/permissions";
  private static final String LOGIN = "/api/auth/login";
  protected static final String DEPARTMENTS = "/api/departments";
  protected static final String USERS = "/api/users";
  protected static final String PERMISSION_TREE = "/api/permissions/tree?systemId=1";
  private static final String PASSWORD = "isolated-stage4-fixture";
  @Autowired
  protected PersonnelProtection fixtureProtection;

  /** 以当前测试上下文的技术配置准备合法的虚构数据变更。 */
  protected ProtectedFixtureData fixtureData() {
    return new ProtectedFixtureData(jdbc, fixtureProtection);
  }

  @Autowired
  TestRestTemplate http;
  @Autowired
  protected JdbcTemplate jdbc;
  @Autowired
  PasswordEncoder encoder;
  @Autowired
  protected DepartmentUseCase departmentService;
  @Autowired
  protected UserQueryUseCase userQueries;
  @Autowired
  protected UserJpaRepository userRows;
  @Autowired
  protected RoleJpaRepository roleRows;
  @Autowired
  protected DepartmentJpaRepository departmentRows;
  @Autowired
  protected IdentityDirectoryGateway directory;
  @Autowired
  protected PlatformTransactionManager transactions;

  /** 专库内构造独立根管理员、部门经理和跨系统无API权限，不触及业务库。 */
  @BeforeEach
  protected void prepareOrganization() {
    ManagementContractFixture.prepare(jdbc, encoder, fixtureProtection);
  }

  /** 通过真实登录取得令牌，不用绕过鉴权的测试身份。 */
  protected String token(int id) {
    ResponseEntity<JsonNode> result =
        call(HttpMethod.POST, LOGIN, "", Map.of("account", "stage4-" + id, "password", PASSWORD));
    assertEquals(200, result.getStatusCode().value(), String.valueOf(result.getBody()));
    return result.getBody().path("data").path("token").asText();
  }

  /** 统一HTTP封装，保留稳定错误响应供契约断言。 */
  protected ResponseEntity<JsonNode> call(HttpMethod method, String path, String token, Object body) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setBearerAuth(token);
    return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
  }
}
