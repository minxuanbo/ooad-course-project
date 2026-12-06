package com.municipal.rbaccore.r03;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对管理端登录资格和本人身份。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R03ManagementIdentityHttpTest extends OrganizationManagementHttpFixture {
  /** 查询本人返回授权级别、可信根资格和当前实际路由。 */
  @Test
  @DisplayName("TC-R03 管理端本人身份返回当前角色级别和实际路由")
  void R03_ManagementIdentityReportsCurrentCapabilities() {
    String admin = token(1);
    JsonNode identity = call(HttpMethod.GET, ME, admin, null).getBody().path("data").path("user");
    assertEquals(5, identity.path("managementLevel").asInt());
    assertTrue(identity.path("globalScope").asBoolean());
    assertEquals(36, identity.path("routes").size());
  }
}
