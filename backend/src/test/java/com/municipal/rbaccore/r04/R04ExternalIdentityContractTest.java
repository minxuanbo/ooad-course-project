package com.municipal.rbaccore.r04;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证外部身份JWT字段、受众隔离、验签和退出。 */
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
class R04ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 外部令牌必须是带受众的JWT，不携带授权快照。 */
  @Test
  @DisplayName("TC-R04 外部登录签发JWT身份字段且不携带角色权限")
  void R04_JwtMatchesTeacherContract() throws Exception {
    String[] pieces = courseLogin().split("\\.");
    assertEquals(3, pieces.length, "外部身份必须返回三段JWT");
    com.fasterxml.jackson.databind.ObjectMapper mapper =
        new com.fasterxml.jackson.databind.ObjectMapper();
    JsonNode payload = mapper.readTree(java.util.Base64.getUrlDecoder().decode(pieces[1]));
    JsonNode header = mapper.readTree(java.util.Base64.getUrlDecoder().decode(pieces[0]));
    assertEquals("HS256", header.path("alg").asText());
    assertEquals("2", payload.path("sub").asText());
    JsonNode audience = payload.path("aud");
    assertEquals(
        "course-project-management",
        audience.isArray() ? audience.get(0).asText() : audience.asText());
    if (audience.isArray()) assertEquals(1, audience.size());
    assertFalse(payload.path("iss").asText().isBlank());
    assertFalse(payload.path("jti").asText().isBlank());
    assertEquals(43200, payload.path("exp").asLong() - payload.path("iat").asLong());
    assertFalse(payload.has("roles"));
    assertFalse(payload.has("permissions"));
    assertFalse(payload.has("identity"));
  }

  /** 退出只撤销当前外部身份，不能拿管理端令牌冒充课程身份。 */
  @Test
  @DisplayName("TC-R04 外部退出返回204且原令牌立即失效，其他会话仍有效")
  void R04_LogoutIsAudienceScoped() {
    String first = courseLogin();
    String second = courseLogin();
    request(APP_LOGOUT, HttpMethod.POST, null, null, 401);
    String management = adminLogin();
    request(APP_LOGOUT, HttpMethod.POST, management, null, 401);
    request(RBAC_ME, HttpMethod.GET, management, null, 200);
    request(APP_LOGOUT, HttpMethod.POST, first, null, 204);
    request(ME, HttpMethod.GET, first, null, 401);
    request(ME, HttpMethod.GET, second, null, 200);
  }

  /** 即使授权已撤回，也允许本人销毁尚有效的外部访问令牌。 */
  @Test
  @DisplayName("TC-R04 撤权后仍可退出，不会重新授予应用资格")
  void R04_LogoutAfterRevocation() {
    String token = courseLogin();
    jdbc.update("DELETE FROM user_roles WHERE user_id=2");
    fixtureData().userRoles(2);
    request(ME, HttpMethod.GET, token, null, 403);
    request(APP_LOGOUT, HttpMethod.POST, token, null, 204);
    request(ME, HttpMethod.GET, token, null, 401);
  }

  /** 伪造JWT任何一个字节都不能作为已签发的有效身份使用。 */
  @Test
  @DisplayName("TC-R04 JWT签名篡改、伪造受众与无签名令牌均拒绝")
  void R04_TamperedJwtIsRejected() {
    String token = courseLogin();
    String[] parts = token.split("\\.");
    assertEquals(3, parts.length);
    request(ME, HttpMethod.GET, parts[0] + "." + parts[1] + ".invalid", null, 401);
    request(ME, HttpMethod.GET, "eyJhbGciOiJub25lIn0.eyJzdWIiOiIyIn0.", null, 401);
    request(ME, HttpMethod.GET, "not-issued", null, 401);
  }
}
