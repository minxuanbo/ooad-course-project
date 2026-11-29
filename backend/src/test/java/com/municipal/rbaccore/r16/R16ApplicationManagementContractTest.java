package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationManagementContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证移除管理应用须满足最后维护者保护。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R16ApplicationManagementContractTest extends ApplicationManagementContractFixture {
  /** 撤销自己的管理受众不能令系统永久失去恢复维护入口。 */
  @Test
  @DisplayName("TC-R16 移除RBAC会触发最后维护者保护并完整回滚")
  void R16_RetainManagementApplication() {
    assertEquals(
        409, call(HttpMethod.DELETE, SYSTEMS + "/1", token(1), null).getStatusCode().value());
    assertTrue(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=1", Boolean.class));
  }
}
