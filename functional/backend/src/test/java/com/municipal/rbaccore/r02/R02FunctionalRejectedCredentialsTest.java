package com.municipal.rbaccore.r02;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** 验证函数式工程的未知账号和两类登录标识的错误密码均不签发令牌。 */
class R02FunctionalRejectedCredentialsTest extends FunctionalManagementFixture {
  /** 未知账号和两类登录标识的错误密码均不签发令牌。 */
  @Test
  @DisplayName("TC-R02 未知账号和两类登录标识的错误密码均不签发令牌")
  void R02_rejectedCredentials() throws Exception {
    for (String account : List.of("fp-no-account", "SG000001", fixturePhone("SG000001"))) {
      ResponseEntity<String> response =
          request("POST", LOGIN, null, Map.of("account", account, "password", "incorrect-password"));
      assertEquals(401, response.getStatusCode().value());
      assertEquals("LOGIN_FAILED", body(response).path("code").asText());
      assertNull(body(response).findValue("token"));
    }
    assertEquals(400, request("POST", LOGIN, null, Map.of("account", "SG000001"))
        .getStatusCode().value());
  }
}
