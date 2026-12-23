package com.municipal.rbaccore.r26;

import com.municipal.rbaccore.shared.ModelDatabaseFixture;
import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 在模型专库中校验多角色、共享权限和关联唯一性。 */
class R26JpaRoleRelationshipTest extends ModelDatabaseFixture {
  /** 持久化并重读整条授权关联，核对多角色、无角色和共享API。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R26 持久化并重读整条授权关联，核对多角色、无角色和共享API。")
  void R26_SavesAndReloadsWholeChainWithMultipleRolesNoRolesAndSharedApi() {
    Sample sample = sample();
    em.clear();
    UserEntity user = users.findById(sample.user().getId()).orElseThrow();
    assertEquals("user-1", user.getUsername());
    assertEquals("unchanged-hash", user.getPasswordHash());
    assertEquals("样例人员", user.getName());
    assertEquals("100000001", user.getPhone());
    assertEquals("样例岗位", user.getPosition());
    assertTrue(user.isEnabled());
    assertEquals("child", user.getDepartment().getCode());
    assertEquals("root", user.getDepartment().getParent().getCode());
    assertEquals(2, user.getRoles().size());
    List<Long> mappedApiIds =
        user.getRoles().stream()
            .flatMap(role -> role.getPermissions().stream())
            .flatMap(permission -> permission.getApis().stream())
            .map(ApiResourceEntity::getId)
            .toList();
    assertEquals(List.of(sample.api().getId(), sample.api().getId()), mappedApiIds);
    PermissionEntity read = permissions.findById(sample.read().getId()).orElseThrow();
    assertEquals(BUTTON, read.getType());
    assertEquals("menu", read.getParent().getCode());
    assertEquals("rbac-core", read.getSystem().getCode());
    UserEntity noRole = users.findById(sample.noRole().getId()).orElseThrow();
    assertTrue(noRole.getRoles().isEmpty());
    assertFalse(noRole.isEnabled());
    assertTrue(
        roles.findAll().stream()
            .filter(role -> role.getCode().equals("empty-role"))
            .findFirst()
            .orElseThrow()
            .getPermissions()
            .isEmpty());
    assertTrue(permissions.findById(sample.menu().getId()).orElseThrow().getApis().isEmpty());
    assertEquals("GET", apis.findById(sample.api().getId()).orElseThrow().getHttpMethod());
    assertEquals(
        "/__t02__/people/{id}",
        apis.findById(sample.api().getId()).orElseThrow().getPathTemplate());
  }

  /** 重复关联必须被联合主键拒绝，不能只依靠集合去重。 */
  @ParameterizedTest
  @ValueSource(strings = {"user_roles", "role_permissions", "permission_apis"})
  @org.junit.jupiter.api.DisplayName("TC-R26 重复关联必须被联合主键拒绝，不能只依靠集合去重。")
  void R26_DuplicateAssociationIsRejectedByMySqlPrimaryKey(String table) {

    sample();

    sqlError(1062, "INSERT INTO " + table + " SELECT * FROM " + table + " LIMIT 1");
  }
}
