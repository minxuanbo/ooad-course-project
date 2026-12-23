package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.service.functional.core.PermissionAssignments;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对接口与权限所属应用的一致性。 */
class R18FunctionalApiOwnershipTest extends PermissionProjectionBoundaryFixture {
  /** 同路径的其他应用接口不能替代本应用映射。 */
  @Test
  @DisplayName("TC-R18 同路径的其他应用接口不能替代本应用映射")
  void R18_apiOwnership() {
    ApiResourceEntity local = new ApiResourceEntity(rbac, "GET", USERS);
    ApiResourceEntity foreign = new ApiResourceEntity(other, "GET", USERS);
    read.mapApi(local);
    assertThrows(IllegalArgumentException.class, () -> read.mapApi(foreign));
    assertEquals(Set.of(local), read.getApis());
    read.unmapApi(local);
    assertTrue(read.getApis().isEmpty());
  }

  /** 权限与接口同属一个应用，清空和查询结果缺失有不同含义。 */
  @Test
  @DisplayName("TC-R18 仅接受完整且同应用的接口编号")
  void R18_completeLocalMapping() {
    assertTrue(PermissionAssignments.mapping(2L, List.of(), Map.of()).orElseThrow().isEmpty());
    assertTrue(PermissionAssignments.mapping(2L, List.of(8L), Map.of(9L, 2L)).isEmpty());
    assertTrue(PermissionAssignments.mapping(2L, List.of(8L), Map.of(8L, 3L)).isEmpty());
    assertTrue(PermissionAssignments.mapping(2L, List.of(8L), Map.of()).isEmpty());
  }
}
