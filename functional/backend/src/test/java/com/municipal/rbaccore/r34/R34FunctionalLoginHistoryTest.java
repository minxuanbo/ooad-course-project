package com.municipal.rbaccore.r34;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对本人登录记录筛选与详情。 */
class R34FunctionalLoginHistoryTest extends FunctionalManagementFixture {
  /** 按账号及事件筛选日志再按编号核对详情。 */
  @Test
  @DisplayName("TC-R34 按账号及事件筛选日志再按编号核对详情")
  void R34_loginHistory() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    String filter = "?username=admin&event=LOGIN_SUCCESS&limit=1";
    JsonNode rows = body(request("GET", LOGS + filter, admin, null)).at("/data/items");
    assertEquals(1, rows.size());
    JsonNode first = rows.get(0);
    String path = LOGS + "/" + first.required("id").asLong();
    assertEquals(first, body(request("GET", path, admin, null)).required("data"));
    assertEquals(401, request("GET", path, null, null).getStatusCode().value());
  }
}
