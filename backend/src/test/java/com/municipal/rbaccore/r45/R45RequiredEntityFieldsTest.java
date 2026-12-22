package com.municipal.rbaccore.r45;

import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import org.junit.jupiter.api.Test;

/** 核对必填字段与关联的实体创建约束。 */
class R45RequiredEntityFieldsTest {
  private final ApplicationSystemEntity system = new ApplicationSystemEntity("sample", "样例系统");

  /** 构造本测试系统中的权限夹具，不生成额外授权。 */
  private PermissionEntity permission(String code, PermissionType type) {

    return new PermissionEntity(system, code, code, type);
  }

  /** 必需字段和关联缺失时立即拒绝创建非法持久化记录。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R45 必需字段和关联缺失时立即拒绝创建非法持久化记录。")
  void R45_RequiredFieldsAndAssociationsRejectMissingValues() {
    DepartmentEntity department = new DepartmentEntity("d", "部门");
    assertThrows(IllegalArgumentException.class, () -> new DepartmentEntity(" ", "部门"));
    assertThrows(IllegalArgumentException.class, () -> new ApplicationSystemEntity("s", " "));
    assertThrows(IllegalArgumentException.class, () -> new RoleEntity("", "角色"));
    assertThrows(IllegalArgumentException.class, () -> new PermissionEntity(null, "p", "权限", MENU));
    assertThrows(IllegalArgumentException.class, () -> permission("p", null));
    assertThrows(
        IllegalArgumentException.class, () -> new ApiResourceEntity(null, "GET", "/sample"));
    assertThrows(
        IllegalArgumentException.class, () -> new ApiResourceEntity(system, " ", "/sample"));
    assertThrows(
        IllegalArgumentException.class, () -> new UserEntity("u", "", "用户", department, true));
    assertThrows(
        IllegalArgumentException.class, () -> new UserEntity("u", "hash", "用户", null, true));
    UserEntity user = new UserEntity("u", "hash", "用户", department, true);
    assertThrows(IllegalArgumentException.class, () -> user.moveTo(null));
    assertThrows(IllegalArgumentException.class, () -> user.assignRole(null));
    assertThrows(
        IllegalArgumentException.class, () -> new RoleEntity("r", "角色").grantPermission(null));
    assertThrows(IllegalArgumentException.class, () -> permission("p", MENU).mapApi(null));
    assertThrows(IllegalArgumentException.class, () -> permission("p", MENU).changeType(null));
  }
}
