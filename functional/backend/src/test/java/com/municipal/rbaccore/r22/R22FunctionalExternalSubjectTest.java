package com.municipal.rbaccore.r22;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalExternalFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** 验证函数式工程的外部令牌只能读取本应用的身份和权限。 */
class R22FunctionalExternalSubjectTest extends FunctionalExternalFixture {
  /** 外部令牌只能读取本应用的身份和权限。 */
  @Test
  @DisplayName("TC-R22 外部令牌只能读取本应用的身份和权限")
  void R22_externalSubject() throws Exception {
    String token = courseLogin();
    JsonNode identity = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("2", identity.required("subject").asText());
    assertEquals("course-project-management", identity.required("system").asText());
    assertFalse(identity.has("passwordHash"));
    assertFalse(identity.has("phone"));
    request("/api/me", HttpMethod.GET, token, null, 401);
  }
}
