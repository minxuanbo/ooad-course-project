package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的同路径的其他应用接口不能替代本应用映射。 */
class R19FunctionalApiOwnershipTest extends PermissionProjectionBoundaryFixture {
  /** 同路径的其他应用接口不能替代本应用映射。 */
  @Test
  @DisplayName("TC-R19 同路径的其他应用接口不能替代本应用映射")
  void R19_apiOwnership() {
    ApiResourceEntity local = new ApiResourceEntity(rbac, "GET", USERS);
    ApiResourceEntity foreign = new ApiResourceEntity(other, "GET", USERS);
    read.mapApi(local);
    assertThrows(IllegalArgumentException.class, () -> read.mapApi(foreign));
    assertEquals(Set.of(local), read.getApis());
    read.unmapApi(local);
    assertTrue(read.getApis().isEmpty());
  }
}
