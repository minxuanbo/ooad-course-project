package com.municipal.rbaccore.r01;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import com.municipal.rbaccore.shared.ProtectedFixtureData;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 核对应用登录拒绝响应及其持久化审计归属。 */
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
class R01ExternalLoginRejectionContractTest extends ExternalIdentityContractFixture {
  private static final String COURSE = "course-project-management";
  private static final String EMPLOYEE = "r26-employee";
  private static final String PHONE = "13800000002";

  /** 在同一个启用应用内分别核对未知、错口令、停用及歧义。 */
  @Test
  @DisplayName("TC-R01 应用登录拒绝未知、错口令、停用及跨用户歧义标识")
  void R01_RejectsUnknownWrongDisabledAndAmbiguousCredentials() {
    reject(credentials("unknown-r01", PASSWORD), 401);
    ProtectedFixtureData data = new ProtectedFixtureData(jdbc, fixtureProtection);
    data.phone(2, PHONE);
    for (String account : List.of(EMPLOYEE, PHONE)) {
      reject(credentials(account, "wrong"), 401);
    }
    data.enabled(2, false);
    for (String account : List.of(EMPLOYEE, PHONE)) {
      reject(credentials(account, PASSWORD), 401);
    }
    data.enabled(2, true);
    data.phone(3, EMPLOYEE);
    reject(credentials(EMPLOYEE, PASSWORD), 401);
  }

  /** 应用登录的账号和口令按协议校验，格式失败仍留下统一最小审计。 */
  @Test
  @DisplayName("TC-R01 应用登录覆盖账号与口令的非法类型和长度边界")
  void R01_ValidatesApplicationCredentials() {
    for (LoginRejectionFixture.InputCase input :
        LoginRejectionFixture.fieldCases(credentials(EMPLOYEE, PASSWORD), "username")) {
      reject(input.payload(), input.status());
    }
  }

  /** 使用真实协议的字段和已登记应用。 */
  private Map<String, Object> credentials(String account, String password) {
    return Map.of("username", account, "password", password, "systems", List.of(COURSE));
  }

  /** 输入拒绝归属 RBAC，已确认目标应用后的凭据失败归属该应用。 */
  private void reject(Map<String, Object> input, int status) {
    ResponseEntity<JsonNode> response = http.postForEntity(LOGIN, input, JsonNode.class);
    LoginRejectionFixture.assertRejected(
        this::auditForRequest, response, response.getBody(), status, LOGIN, status == 401 ? COURSE : "rbac");
  }
}
