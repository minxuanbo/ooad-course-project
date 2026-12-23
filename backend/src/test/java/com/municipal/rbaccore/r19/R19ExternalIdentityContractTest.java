package com.municipal.rbaccore.r19;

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

/** 验证停用应用拒绝运行通行而仍可维护目录。 */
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
class R19ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 停用后既有授权可继续维护，但不能用于运行中的访问。 */
  @Test
  @DisplayName("TC-R19 停用的应用可规划授权但立即拒绝旧会话、短码与新登录")
  void R19_DisabledApplicationFailsClosed() {
    String token = courseLogin();
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=2");
    request(ME, HttpMethod.GET, token, null, 403);
    request(CHECK, HttpMethod.GET, token, null, 403);
    request(
        LOGIN,
        HttpMethod.POST,
        null,
        Map.of(
            "username",
            "r26-employee",
            "password",
            PASSWORD,
            "systems",
            List.of("course-project-management")),
        403);
    String administrator = adminLogin();
    request(ROLE_PERMISSIONS, HttpMethod.PUT, administrator, Map.of("ids", List.of(100, 101)), 200);
    assertTrue(Boolean.FALSE.equals(
        jdbc.queryForObject("SELECT enabled FROM systems WHERE id=2", Boolean.class)));
  }
}
