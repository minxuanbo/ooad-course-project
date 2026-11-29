package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对并发修改和最后维护者保护。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R16HttpMaintenanceProtectionTest extends ManagementHttpFixture {
  /** 首次可信基线也必须具有完整K，分散的人员管理角色不能拼成全局维护者。 */
  @Test
  @DisplayName("TC-R16 最后一名完整维护者保护按实际K并整体回滚")
  void R16_ProtectsLastCompleteMaintainer() {
    assertEquals(
        "LAST_ADMIN_REQUIRED",
        assertThrows(
                BusinessException.class,
                () ->
                    new TransactionTemplate(transactions)
                        .executeWithoutResult(
                            status -> {
                              maintenance.lock();
                              users.findById(id("admin")).orElseThrow().setEnabled(false);
                              maintenance.retainOne();
                            }))
            .getCode());
    assertEquals(
        true,
        jdbc.queryForObject("SELECT enabled FROM users WHERE username='admin'", Boolean.class));
  }
}
