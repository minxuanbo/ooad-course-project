package com.municipal.rbaccore.r20;

import com.municipal.rbaccore.shared.ModelDatabaseFixture;
import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import java.util.*;
import org.junit.jupiter.api.Test;

/** 在模型专库中校验应用内编码及路径唯一性。 */
class R20JpaApplicationIsolationTest extends ModelDatabaseFixture {
  /** 系统内唯一不应错误扩大为跨系统唯一。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R20 系统内唯一不应错误扩大为跨系统唯一。")
  void R20_SameCodesAndApiTemplatesAreAllowedAcrossDifferentSystems() {
    Sample sample = sample();
    ApplicationSystemEntity second =
        systems.saveAndFlush(new ApplicationSystemEntity("second-system", "第二系统样例"));
    permissions.saveAndFlush(new PermissionEntity(second, "menu", "相同编码不同系统", MENU));
    apis.saveAndFlush(new ApiResourceEntity(second, "GET", sample.api().getPathTemplate()));
    em.clear();
    assertEquals(2, systems.count());
    assertEquals(4, permissions.count());
    assertEquals(2, apis.count());
  }
}
