package com.municipal.rbaccore.r29;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ApplicationPermissions;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证区分未知操作、已登记未获授和已获授，忽略目录外授权。 */
class R29FunctionalOperationTest {

  /** 区分未知操作、已登记未获授和已获授，忽略目录外授权。 */
  @Test
  @DisplayName("TC-R29 区分未知操作、已登记未获授和已获授，忽略目录外授权")
  void R29_Operation() {
    List<String> visible = List.of("outside", "read");
    Set<String> catalog = Set.of("read", "write");
    assertThat(ApplicationPermissions.operation(visible, catalog, "outside")).isEmpty();
    assertThat(ApplicationPermissions.operation(visible, catalog, "write")).contains(false);
    assertThat(ApplicationPermissions.operation(visible, catalog, "read")).contains(true);
  }
}
