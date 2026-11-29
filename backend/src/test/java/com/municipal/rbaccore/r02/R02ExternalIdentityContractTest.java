package com.municipal.rbaccore.r02;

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

/** 验证课程应用认证拒绝无效输入、口令和停用账号。 */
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
class R02ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 错口令、账号停用和未经接入的systems输入均失败关闭。 */
  @Test
  @DisplayName("TC-R02 课程认证拒绝错口令停用账号及伪造系统")
  void R02_InvalidIdentityFailsClosed() {
    request(
        LOGIN,
        HttpMethod.POST,
        null,
        Map.of(
            "username",
            "r29-employee",
            "password",
            "wrong",
            "systems",
            List.of("course-project-management")),
        401);
    request(
        LOGIN,
        HttpMethod.POST,
        null,
        Map.of("username", "r29-employee", "password", PASSWORD, "systems", List.of("rbac")),
        400);
    String token = courseLogin();
    jdbc.update("UPDATE users SET enabled=0 WHERE id=2");
    request(ME, HttpMethod.GET, token, null, 401);
  }
}
