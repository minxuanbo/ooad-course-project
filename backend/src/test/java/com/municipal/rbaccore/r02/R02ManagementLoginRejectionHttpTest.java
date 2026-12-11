package com.municipal.rbaccore.r02;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 核对管理端无效登录请求、统一拒绝响应和持久化审计。 */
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
class R02ManagementLoginRejectionHttpTest extends ManagementHttpFixture {
  /** 未知账号和跨用户双标识碰撞都不能签发令牌。 */
  @Test
  @DisplayName("TC-R02 管理登录拒绝未知和跨用户歧义标识并记录审计")
  void R02_RejectsUnknownAndAmbiguousAccount() throws Exception {
    reject(Map.of("account", "unknown-t05-account", "password", PASSWORD), 401);

    long collision = fixture("t05-collision", "SG000001", "employee", PASSWORD);
    try {
      reject(Map.of("account", "SG000001", "password", PASSWORD), 401);
    } finally {
      removeFixture(collision);
    }
  }

  /** 工号和手机号均按实际账号状态和凭据判定。 */
  @Test
  @DisplayName("TC-R02 工号及手机号的停用账号和错误口令均返回401")
  void R02_DisabledAndWrongPasswordAreUniform() throws Exception {
    String phone =
        fixturePhone("SG000001");
    try {
      jdbc.update("UPDATE users SET enabled=0 WHERE username='SG000001'");
      fixtureData().person(id("SG000001"));
      for (String account : List.of("SG000001", phone)) {
        reject(Map.of("account", account, "password", PASSWORD), 401);
      }
    } finally {
      jdbc.update("UPDATE users SET enabled=1 WHERE username='SG000001'");
      fixtureData().person(id("SG000001"));
    }
    for (String account : List.of("SG000001", phone)) {
      reject(Map.of("account", account, "password", "wrong-password"), 401);
    }
  }

  /** 登录格式错误和合法但不匹配的凭据使用不同响应。 */
  @Test
  @DisplayName("TC-R02 登录字段分别检查必填、类型、长度及凭据原值")
  void R02_ValidatesLoginInput() throws Exception {
    Map<String, Object> valid = Map.of("account", "SG000001", "password", PASSWORD);
    for (LoginRejectionFixture.InputCase input : LoginRejectionFixture.fieldCases(valid, "account")) {
      reject(input.payload(), input.status());
    }
  }

  /** 通过真实管理端登录入口提交一次预期失败的请求。 */
  private void reject(Map<String, Object> input, int status) throws Exception {
    ResponseEntity<String> response = request("POST", LOGIN, null, input);
    LoginRejectionFixture.assertRejected(this::auditForRequest, response, body(response), status, LOGIN, "rbac");
  }
}
