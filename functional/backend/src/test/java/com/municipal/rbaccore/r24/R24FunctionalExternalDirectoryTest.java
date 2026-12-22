package com.municipal.rbaccore.r24;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalExternalFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** 验证函数式工程的撤销外部查人权限后同一令牌不可再读目标。 */
class R24FunctionalExternalDirectoryTest extends FunctionalExternalFixture {
  /** 撤销外部查人权限后同一令牌不可再读目标。 */
  @Test
  @DisplayName("TC-R24 撤销外部查人权限后同一令牌不可再读目标")
  void R24_externalDirectory() throws Exception {
    String token = courseLogin();
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id IN (107,108)");
    jdbc.update("INSERT INTO role_permissions VALUES(2,107)");
    fixtureData().rolePermissions(2);
    JsonNode user = request(USER_LOOKUP, HttpMethod.GET, token, null, 200);
    assertEquals("3", user.required("userId").asText());
    assertEquals("r29-unassigned", user.required("no").asText());
    assertFalse(user.has("phone"));
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id=107");
    fixtureData().rolePermissions(2);
    request(USER_LOOKUP, HttpMethod.GET, token, null, 403);
  }
}
