package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证外部应用映射和前端来源按应用隔离。 */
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
class R21ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 映射必须属于课程系统，API停用也不能继续导出对应短权限码。 */
  @Test
  @DisplayName("TC-R21 拒绝跨系统映射并按API状态实时关闭课程权限")
  void R21_CrossSystemMappingAndApiState() {
    String course = courseLogin();
    String admin = adminLogin();
    request(PERMISSION_APIS, HttpMethod.PUT, admin, Map.of("ids", List.of(1)), 400);
    assertTrue(
        request(ME, HttpMethod.GET, course, null, 200)
            .path("permissions")
            .toString()
            .contains("\"TC\""));
    request(API_STATE, HttpMethod.PATCH, admin, Map.of("enabled", false), 200);
    assertFalse(
        request(ME, HttpMethod.GET, course, null, 200)
            .path("permissions")
            .toString()
            .contains("\"TC\""));
  }

  /** 浏览器身份直连只允许配置来源，管理端不会沿用课程CORS规则。 */
  @Test
  @DisplayName("TC-R21 课程前端CORS仅放行显式来源")
  void R21_CorsOnlyAllowsConfiguredOrigin() {
    HttpHeaders headers = new HttpHeaders();
    headers.setOrigin("http://127.0.0.1:5174");
    headers.setAccessControlRequestMethod(HttpMethod.GET);
    headers.setAccessControlRequestHeaders(List.of("authorization"));
    ResponseEntity<String> accepted =
        http.exchange(ME, HttpMethod.OPTIONS, new HttpEntity<>(headers), String.class);
    assertEquals("http://127.0.0.1:5174", accepted.getHeaders().getAccessControlAllowOrigin());
    headers.setOrigin("http://unapproved.invalid");
    assertEquals(
        403,
        http.exchange(ME, HttpMethod.OPTIONS, new HttpEntity<>(headers), String.class)
            .getStatusCode()
            .value());
  }
}
