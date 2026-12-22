package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.municipal.rbaccore.service.functional.core.ApplicationAvailability;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 外部应用同时接受新旧状态字段。 */
class R18FunctionalAvailabilityTest {
  /** 仅改名称不影响状态，单字段与相符的双字段均可表达启停。 */
  @Test
  @DisplayName("TC-R18 外部应用状态的缺省、单字段和双字段组合")
  void R18_statusCombinations() {
    assertEquals(ApplicationAvailability.KEEP, ApplicationAvailability.decide(null, null));
    for (Boolean enabled : new Boolean[] {true, false}) {
      ConnectionStatus status = enabled ? ConnectionStatus.CONNECTED : ConnectionStatus.PENDING;
      ApplicationAvailability expected =
          enabled ? ApplicationAvailability.ENABLE : ApplicationAvailability.DISABLE;
      assertEquals(expected, ApplicationAvailability.decide(enabled, null));
      assertEquals(expected, ApplicationAvailability.decide(null, status));
      assertEquals(expected, ApplicationAvailability.decide(enabled, status));
      assertEquals(ApplicationAvailability.CONFLICT, ApplicationAvailability.decide(!enabled, status));
    }
  }
}
