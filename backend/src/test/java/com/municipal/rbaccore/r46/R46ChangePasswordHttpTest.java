package com.municipal.rbaccore.r46;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 验证改密只能作用于本人，拒绝时保留口令与所有会话。 */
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
class R46ChangePasswordHttpTest extends ManagementHttpFixture {
  private static final String PATH = "/api/me/password";
  private static final String ACCOUNT = "r46-self";
  private static final String NEW_PASSWORD = " 新口令-with-spaces ";

  @Autowired
  private IdentityTokenStore identities;

  /** 真实账号、多个会话和其他应用令牌，覆盖签名再生成和改密后的登录。 */
  @Test
  @DisplayName("TC-R46-A 仅修改本人密码，提交后撤销本人各受众令牌并保留其他账号")
  void R46_changeOwnPassword() throws Exception {
    long role = createRole("r46-login-only", "rbac.login");
    long id = fixture(ACCOUNT, null, "r46-login-only", PASSWORD);
    try {
      IdentityTokenStore.LoginAttempt pending = identities.beginLogin();
      String first = token(ACCOUNT, PASSWORD);
      String second = token(ACCOUNT, PASSWORD);
      String other = token("SG000001", PASSWORD);
      String external = "Bearer " + identities.beginLogin().issue(id, "course");
      assertEquals(401, change(external, PASSWORD, NEW_PASSWORD, NEW_PASSWORD).getStatusCode().value());
      ResponseEntity<String> saved = change(first, PASSWORD, NEW_PASSWORD, NEW_PASSWORD);
      assertEquals(200, saved.getStatusCode().value());
      assertFalse(String.valueOf(saved.getBody()).contains(NEW_PASSWORD));
      assertEquals(401, request("GET", ME, first, null).getStatusCode().value());
      assertEquals(401, request("GET", ME, second, null).getStatusCode().value());
      assertThrows(BusinessException.class, () -> identities.requireForSystem(external, "course"));
      assertEquals(200, request("GET", ME, other, null).getStatusCode().value());
      // 模拟另一个登录在改密前开始校验，提交后才尝试签发。
      assertThrows(BusinessException.class, () -> pending.issue(id, "rbac"));
      assertThrows(BusinessException.class, () -> pending.issue(id, "course"));
      assertNotNull(pending.issue(id("SG000001"), "rbac"));
      assertEquals(401, request("POST", LOGIN, null,
          Map.of("account", ACCOUNT, "password", PASSWORD)).getStatusCode().value());
      assertEquals(200, request("GET", ME, token(ACCOUNT, NEW_PASSWORD), null).getStatusCode().value());
    } finally {
      removeFixture(id);
      removeRole(role);
    }
  }

  /** 格式失败与凭据失败均不得写入哈希或提前注销。 */
  @Test
  @DisplayName("TC-R46-B 拒绝无身份、错误旧密码、不一致、空白、复用及超长新密码")
  void R46_rejectInvalidChanges() throws Exception {
    long id = fixture(ACCOUNT, null, "company-leader", PASSWORD);
    try {
      String bearer = token(ACCOUNT, PASSWORD);
      assertEquals(401, change(null, PASSWORD, NEW_PASSWORD, NEW_PASSWORD).getStatusCode().value());
      for (String missing : List.of("oldPassword", "newPassword", "confirmPassword")) {
        Map<String, String> input = new HashMap<>(
            Map.of("oldPassword", PASSWORD, "newPassword", NEW_PASSWORD, "confirmPassword", NEW_PASSWORD));
        input.remove(missing);
        assertEquals(400, request("PUT", PATH, bearer, input).getStatusCode().value());
      }
      ResponseEntity<String> wrong = change(bearer, "wrong-old", NEW_PASSWORD, NEW_PASSWORD);
      assertEquals(400, wrong.getStatusCode().value());
      assertEquals("OLD_PASSWORD_INCORRECT", body(wrong).path("code").asText());
      assertEquals(400, change(bearer, PASSWORD, NEW_PASSWORD, "different").getStatusCode().value());
      ResponseEntity<String> reused = change(bearer, PASSWORD, PASSWORD, PASSWORD);
      assertEquals(400, reused.getStatusCode().value());
      assertEquals("PASSWORD_UNCHANGED", body(reused).path("code").asText());
      for (String invalid : List.of("", "   ", "\u00a0", "\ufeff", "密".repeat(24) + "a")) {
        assertEquals(400, change(bearer, PASSWORD, invalid, invalid).getStatusCode().value());
      }
      assertEquals(200, request("GET", ME, bearer, null).getStatusCode().value());
      String limit = "密".repeat(24);
      assertEquals(200, change(bearer, PASSWORD, limit, limit).getStatusCode().value());
      assertNotNull(token(ACCOUNT, limit));
    } finally {
      removeFixture(id);
    }
  }

  /** 目标必须来自令牌，登录资格撤回后即使知道旧密码也不能改密。 */
  @Test
  @DisplayName("TC-R46-F 拒绝指定目标账号及已失去登录资格的会话")
  void R46_rejectTargetOrRevokedLogin() throws Exception {
    long id = fixture(ACCOUNT, null, "company-leader", PASSWORD);
    try {
      String bearer = token(ACCOUNT, PASSWORD);
      Map<String, Object> input =
          Map.of(
              "oldPassword", PASSWORD, "newPassword", NEW_PASSWORD,
              "confirmPassword", NEW_PASSWORD, "userId", id("SG000001"));
      assertEquals(400, request("PUT", PATH, bearer, input).getStatusCode().value());
      jdbc.update("DELETE FROM user_roles WHERE user_id=?", id);
      fixtureData().userRoles(id);
      ResponseEntity<String> denied = change(bearer, PASSWORD, NEW_PASSWORD, NEW_PASSWORD);
      assertEquals(403, denied.getStatusCode().value());
      assertEquals("MANAGEMENT_ACCESS_DENIED", body(denied).path("code").asText());
    } finally {
      removeFixture(id);
    }
  }

  /** 改密与会话失效以同一个事务提交为界。 */
  @Test
  @DisplayName("TC-R46-E 事务回滚时已登记的撤销操作不生效")
  void R46_rollbackKeepsSessions() {
    Long id = id("SG000001");
    IdentityTokenStore.LoginAttempt pending = identities.beginLogin();
    String header = "Bearer " + identities.beginLogin().issue(id, "rbac");
    try {
      new TransactionTemplate(transactions).executeWithoutResult(status -> {
        identities.revokeUserAfterCommit(id);
        assertEquals(id, identities.require(header));
        status.setRollbackOnly();
      });
      assertEquals(id, identities.require(header));
      assertNotNull(pending.issue(id, "rbac"));
    } finally {
      identities.revoke(header);
    }
  }

  /** 使用公开契约，不提供目标账号或任意用户编号。 */
  private ResponseEntity<String> change(String bearer, String old, String next, String confirm)
      throws Exception {
    return request("PUT", PATH, bearer,
        Map.of("oldPassword", old, "newPassword", next, "confirmPassword", confirm));
  }
}
