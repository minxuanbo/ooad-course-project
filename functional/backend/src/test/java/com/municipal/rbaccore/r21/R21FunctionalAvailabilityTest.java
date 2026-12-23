package com.municipal.rbaccore.r21;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAccess.Scope;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证挂载变更仅在影响任职资格时核对占用，撤销时区分覆盖与移除。 */
class R21FunctionalAvailabilityTest {

  /** 挂载变更仅在影响任职资格时核对占用，撤销时区分覆盖与移除。 */
  @Test
  @DisplayName("TC-R21 挂载变更仅在影响任职资格时核对占用，撤销时区分覆盖与移除")
  void R21_Availability() {
    Scope custom = new Scope(true, false, null, Map.of());
    Scope legacy = new Scope(true, true, 1L, Map.of(2L, false));
    Set<Long> path = Set.of(1L, 2L);
    assertThat(RoleAccess.availability(custom, 2L, path, true).checkAssignments()).isFalse();
    assertThat(RoleAccess.availability(custom, 2L, path, true).explicit()).isTrue();
    assertThat(RoleAccess.availability(custom, 2L, path, false).explicit()).isNull();
    assertThat(RoleAccess.availability(legacy, 2L, path, false).explicit()).isFalse();
    assertThat(RoleAccess.availability(legacy, 2L, path, false).checkAssignments()).isFalse();
    assertThat(RoleAccess.availability(legacy, 2L, path, true).checkAssignments()).isTrue();
    Scope attached = new Scope(true, false, null, Map.of(2L, true));
    assertThat(RoleAccess.availability(attached, 2L, path, false).checkAssignments()).isTrue();
  }
}
