package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对可读范围与写权限的独立判断。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R11ProtectedPersonnelWritesHttpTest extends OrganizationManagementHttpFixture {
  /** 同级人员角色、停用和调动都只读，不能利用不同写入口绕过。 */
  @Test
  @DisplayName("TC-R11 同级人员所有写操作拒绝")
  void R11_PeerProtection() {
    String token = token(2);
    assertEquals(
        403,
        call(HttpMethod.PATCH, USERS + "/3/status", token, Map.of("enabled", false))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.PUT, USERS + "/3/roles", token, Map.of("ids", List.of()))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.PUT, USERS + "/3/department", token, Map.of("departmentId", 3))
            .getStatusCode()
            .value());
  }
}
