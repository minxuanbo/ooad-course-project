package com.municipal.rbaccore.r03;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对同一账号的会话隔离。 */
class R03FunctionalSingleLogoutTest extends FunctionalManagementFixture {
  /** 退出一个会话不影响同一员工的另一个会话。 */
  @Test
  @DisplayName("TC-R03 退出一个会话不影响同一员工的另一个会话")
  void R03_singleLogout() throws Exception {
    String first = token("SG000001", PASSWORD);
    String second = token("SG000001", PASSWORD);
    assertEquals(200, request("POST", LOGOUT, first, null).getStatusCode().value());
    assertEquals(401, request("GET", ME, first, null).getStatusCode().value());
    assertEquals(200, request("GET", ME, second, null).getStatusCode().value());
  }
}
