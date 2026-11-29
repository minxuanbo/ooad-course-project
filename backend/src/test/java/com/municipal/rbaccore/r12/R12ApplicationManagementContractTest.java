package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationManagementContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证应用目录按字面关键词计算筛选总数。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R12ApplicationManagementContractTest extends ApplicationManagementContractFixture {
  /** 应用目录针对关键词做不区分大小写的字面搜索。 */
  @Test
  @DisplayName("TC-R12 应用目录按字面关键词计算筛选总数")
  void R12_SearchByLiteralKeyword() {
    String admin = token(1);
    assertEquals(
        1,
        call(HttpMethod.GET, SYSTEMS + "/page?q=RBAC", admin, null)
            .getBody()
            .path("data")
            .path("total")
            .asInt());
    assertEquals(
        0,
        call(HttpMethod.GET, SYSTEMS + "/page?q=%25", admin, null)
            .getBody()
            .path("data")
            .path("total")
            .asInt());
    assertEquals(
        400,
        call(HttpMethod.GET, SYSTEMS + "/page?enabled=yes", admin, null).getStatusCode().value());
  }
}
