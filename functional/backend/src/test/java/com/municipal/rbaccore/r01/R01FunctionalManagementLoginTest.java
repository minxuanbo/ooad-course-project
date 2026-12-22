package com.municipal.rbaccore.r01;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** 验证函数式工程的同一员工用工号和手机号分别登录后身份一致且会话独立。 */
class R01FunctionalManagementLoginTest extends FunctionalManagementFixture {
  /** 同一员工用工号和手机号分别登录后身份一致且会话独立。 */
  @Test
  @DisplayName("TC-R01 同一员工用工号和手机号分别登录后身份一致且会话独立")
  void R01_managementLogin() throws Exception {
    String username = "SG000001";
    String byNumber = token(username, PASSWORD);
    String byPhone = token(fixturePhone(username), PASSWORD);
    assertNotEquals(byNumber, byPhone);
    for (String bearer : List.of(byNumber, byPhone)) {
      ResponseEntity<String> response = request("GET", ME, bearer, null);
      assertEquals(200, response.getStatusCode().value());
      assertStoredIdentity(body(response).at("/data/user"), username);
    }
  }
}
