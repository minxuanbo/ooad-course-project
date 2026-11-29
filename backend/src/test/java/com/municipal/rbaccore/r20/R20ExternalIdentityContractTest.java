package com.municipal.rbaccore.r20;

import static org.junit.jupiter.api.Assertions.*;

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

/** 验证待接入应用拒绝运行通行而仍可维护目录。 */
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
class R20ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 待接入不因已有角色、菜单或真实路由映射获得运行通行能力。 */
  @Test
  @DisplayName("TC-R20 待接入目录可规划授权但立即拒绝旧会话、短码与新登录")
  void R20_PendingApplicationFailsClosed() {
    String token = courseLogin();
    jdbc.update("UPDATE systems SET connection_status='PENDING' WHERE id=2");
    request(ME, HttpMethod.GET, token, null, 403);
    request(CHECK, HttpMethod.GET, token, null, 403);
    request(
        LOGIN,
        HttpMethod.POST,
        null,
        Map.of(
            "username",
            "r29-employee",
            "password",
            PASSWORD,
            "systems",
            List.of("course-project-management")),
        403);
    String administrator = adminLogin();
    request(ROLE_PERMISSIONS, HttpMethod.PUT, administrator, Map.of("ids", List.of(100, 101)), 200);
    assertTrue(
        request(SYSTEMS, HttpMethod.GET, administrator, null, 200)
            .path("data")
            .toString()
            .contains("PENDING"));
  }
}
