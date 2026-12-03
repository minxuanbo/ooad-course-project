package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证管理端授权变更立即反映到外部身份会话。 */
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
class R05ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  private static final String EMPLOYEE_STATUS = "/api/users/2/status";

  /** 真正通过RBAC角色接口撤权，旧课程令牌的下一次查询立即得到最新权限。 */
  @Test
  @DisplayName("TC-R05 RBAC角色写入实时撤回课程权限且保留课程身份")
  void R05_RevocationUsesCurrentRelations() {
    String course = courseLogin();
    request(
        ROLE_PERMISSIONS, HttpMethod.PUT, adminLogin(), Map.of("ids", List.of(100, 101, 102)), 200);
    JsonNode identity = request(ME, HttpMethod.GET, course, null, 200);
    assertFalse(identity.path("permissions").toString().contains("\"TC\""));
    assertEquals("r29-course", identity.path("roles").get(0).asText());
  }

  /** 人员角色替换是真实管理写入，不能靠重新登录或刷新令牌体现撤权。 */
  @Test
  @DisplayName("TC-R05 人员角色撤回和恢复在原课程令牌下一请求生效")
  void R05_PersonRoleChangesAreImmediate() {
    String token = courseLogin();
    String admin = adminLogin();
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(3)), 200);
    assertEquals(
        "APPLICATION_ACCESS_DENIED",
        request(ME, HttpMethod.GET, token, null, 403).path("code").asText());
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(2)), 200);
    request(ME, HttpMethod.GET, token, null, 200);
  }

  /** 停用提交后，仍在有效期内的外部令牌也失去本人查询资格。 */
  @Test
  @DisplayName("TC-R05 人员停用落库后原外部令牌的下一次请求返回401")
  void R05_DisabledUserLosesExternalSessionAccess() {
    String token = courseLogin();
    request(ME, HttpMethod.GET, token, null, 200);
    request(EMPLOYEE_STATUS, HttpMethod.PATCH, adminLogin(), Map.of("enabled", false), 200);
    assertEquals(false, jdbc.queryForObject("SELECT enabled FROM users WHERE id=2", Boolean.class));
    assertEquals("SESSION_INVALID", request(ME, HttpMethod.GET, token, null, 401).path("code").asText());
  }
}
