package com.municipal.rbaccore.r35;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalExternalFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** 核对外部身份的应用隔离。 */
class R35FunctionalExternalSubjectTest extends FunctionalExternalFixture {
  private static final String MANAGEMENT_ME = "/api/me";

  /** 外部令牌只能读取本应用的身份和权限。 */
  @Test
  @DisplayName("TC-R35 外部令牌只能读取本应用的身份和权限")
  void R35_externalSubject() throws Exception {
    String token = courseLogin();
    JsonNode identity = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("2", identity.required("subject").asText());
    assertEquals("course-project-management", identity.required("system").asText());
    assertFalse(identity.has("passwordHash"));
    assertFalse(identity.has("phone"));
    request(MANAGEMENT_ME, HttpMethod.GET, token, null, 401);
  }
}
