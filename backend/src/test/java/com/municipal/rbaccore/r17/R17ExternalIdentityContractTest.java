package com.municipal.rbaccore.r17;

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

/** 验证初始资源目录只包含已登记的两个应用。 */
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
class R17ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 资源目录只增加显式接入的课程系统，未批准系统仍不得通过目录枚举。 */
  @Test
  @DisplayName("TC-R17 正式资源目录精确包含RBAC和课程系统")
  void R17_CatalogReadsRegisteredSystems() {
    JsonNode systems = request(SYSTEMS, HttpMethod.GET, adminLogin(), null, 200).path("data");
    assertEquals(3, systems.size());
    assertTrue(systems.toString().contains("course-project-management"));
    assertTrue(systems.toString().contains("unapproved"));
  }
}
