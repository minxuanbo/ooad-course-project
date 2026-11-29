package com.municipal.rbaccore.r03;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证各应用分别检查登录资格和管理端准入。 */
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
class R03ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 工号认证与教师准入独立于RBAC管理准入，两个令牌受众不能混用。 */
  @Test
  @DisplayName("TC-R03 课程应用准入独立于RBAC管理准入，身份令牌按系统隔离")
  void R03_CourseLoginDoesNotBypassManagement() {
    String token = courseLogin();
    JsonNode identity = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("2", identity.path("subject").asText());
    assertEquals("r29-course", identity.path("roles").get(0).asText());
    assertTrue(identity.path("permissions").toString().contains("\"TC\""));
    assertEquals(
        "course-project-management",
        jdbc.queryForObject(
            "SELECT app_code FROM authorization_logs WHERE event_type='LOGIN_SUCCESS' AND"
                + " request_path='/auth/login' ORDER BY id DESC LIMIT 1",
            String.class));
    request(
        RBAC_LOGIN,
        HttpMethod.POST,
        null,
        Map.of("account", "r29-employee", "password", PASSWORD),
        403);
    request(RBAC_ME, HttpMethod.GET, token, null, 401);
    request(ME, HttpMethod.GET, adminLogin(), null, 401);
  }

  /** 无教师标记和系统停用不能通过普通员工的账号凭据绕过准入。 */
  @Test
  @DisplayName("TC-R03 教师准入、系统启用和未知短码均失败关闭")
  void R03_ApplicationEligibilityAndUnknownPermission() {
    assertEquals(
        "APPLICATION_ACCESS_DENIED",
        request(
                LOGIN,
                HttpMethod.POST,
                null,
                Map.of(
                    "username",
                    "r29-unassigned",
                    "password",
                    PASSWORD,
                    "systems",
                    List.of("course-project-management")),
                403)
            .path("code")
            .asText());
    String token = courseLogin();
    assertFalse(
        request(UNKNOWN_PERMISSION, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=2");
    request(ME, HttpMethod.GET, token, null, 403);
  }
}
