package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.ApplicationPermissions;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Contribution;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Grant;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Permission;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的两项直接角色贡献同一权限时只返回一次并保留两个来源。 */
class R13FunctionalPermissionUnionTest {
  /** 两项直接角色贡献同一权限时只返回一次并保留两个来源。 */
  @Test
  @DisplayName("TC-R13 两项直接角色贡献同一权限时只返回一次并保留两个来源")
  void R13_permissionUnion() {
    Permission permission = new Permission(6L, "READ", true, false, List.of());
    Contribution shared = new Contribution("source", Set.of(6L));
    List<Grant> grants = List.of(
        new Grant("reader", List.of(shared)),
        new Grant("manager", List.of(shared)));
    ApplicationIdentityResult result =
        ApplicationPermissions.project(2L, "example", List.of(permission), grants);
    assertEquals(List.of("READ"), result.permissions());
    assertEquals(List.of("manager", "reader"), result.roles());
    assertEquals(Set.of("reader", "manager", "source"), result.operationRoleCodes());
  }
}
