package com.municipal.rbaccore.r46;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的确认密码不匹配时保留原密码和当前会话。 */
class R46FunctionalPasswordConfirmationTest extends FunctionalManagementFixture {
  /** 确认密码不匹配时保留原密码和当前会话。 */
  @Test
  @DisplayName("TC-R46 确认密码不匹配时保留原密码和当前会话")
  void R46_passwordConfirmation() throws Exception {
    String bearer = token("SG000001", PASSWORD);
    Map<String, String> command = Map.of(
        "oldPassword", PASSWORD, "newPassword", "new-password", "confirmPassword", "other-password");
    assertEquals(400, request("PUT", ME + "/password", bearer, command).getStatusCode().value());
    assertEquals(200, request("GET", ME, bearer, null).getStatusCode().value());
    assertNotEquals(bearer, token("SG000001", PASSWORD));
  }
}
