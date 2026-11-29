package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OnboardingContractFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证应用配置写故障整体回滚目录与关联。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R37OnboardingContractTest extends OnboardingContractFixture {
  /** 故障发生在已写部分目录之后，整事务仍须回滚并翻译稳定冲突。 */
  @Test
  @DisplayName("TC-R37 真实MySQL接入元数据写故障回滚目录与全部关系")
  void R37_DatabaseFailureRollsBack() {
    String admin = token();
    long before = jdbc.queryForObject("SELECT COUNT(*) FROM permissions", Long.class);
    jdbc.execute(
        "CREATE TRIGGER r35_fail_profile BEFORE INSERT ON application_profiles FOR EACH ROW SIGNAL"
            + " SQLSTATE '45000' SET MESSAGE_TEXT='isolated write failure'");
    try {
      JsonNode result =
          call(
              HttpMethod.POST,
              WIZARD + "/complete",
              admin,
              Map.of("plan", plan(admin), "businessConfirmed", true, "revocationConfirmed", true),
              409);
      assertEquals("DATA_CONFLICT", result.path("code").asText());
      assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM permissions", Long.class));
      assertEquals(
          0,
          jdbc.queryForObject(
              "SELECT COUNT(*) FROM api_resources WHERE system_id=2", Integer.class));
    } finally {
      jdbc.execute("DROP TRIGGER r35_fail_profile");
    }
  }
}
