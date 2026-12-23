package com.municipal.rbaccore.r33;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证有日志读取权限的账号可按登记应用筛选记录。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R33ExternalAuditVisibilityContractTest extends ExternalIdentityContractFixture {
  /** 日志筛选目录沿日志读取权限提供，不能要求用户另有资源配置权限。 */
  @Test
  @DisplayName("TC-R33 仅日志权限的根账号可选全部登记系统并查到课程登录记录")
  void R33_LogPageIncludesSystemsWithoutResourcePermission() {
    courseLogin();
    jdbc.update(
        "DELETE rp FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id WHERE"
            + " rp.role_id=1 AND p.code NOT IN ('rbac.logs.read','rbac.login')");
    fixtureData().rolePermissions(1);
    String token = adminLogin();
    JsonNode page =
        request(
                LOGS + "?appCode=course-project-management&event=LOGIN_SUCCESS",
                HttpMethod.GET,
                token,
                null,
                200)
            .path("data");
    assertEquals(3, page.path("systems").size());
    assertTrue(page.path("systems").toString().contains("course-project-management"));
    assertEquals(1, page.path("total").asInt());
    assertEquals("LOGIN_SUCCESS", page.path("items").get(0).path("eventType").asText());
    request(SYSTEMS, HttpMethod.GET, token, null, 403);
  }
}
