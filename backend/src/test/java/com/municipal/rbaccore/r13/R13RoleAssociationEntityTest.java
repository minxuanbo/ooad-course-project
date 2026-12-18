package com.municipal.rbaccore.r13;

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

/** 核对角色关联通过显式方法维护。 */
class R13RoleAssociationEntityTest {
  private final ApplicationSystemEntity system = new ApplicationSystemEntity("sample", "样例系统");

  /** 构造本测试系统中的权限夹具，不生成额外授权。 */
  private PermissionEntity permission(String code, PermissionType type) {

    return new PermissionEntity(system, code, code, type);
  }

  /** 暴露的关联集合只读，调用者不能直接绕过数据一致性检查。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R13 暴露的关联集合只读，调用者不能直接绕过数据一致性检查。")
  void R13_AssociationCollectionsCannotBypassEntityGuards() {
    DepartmentEntity department = new DepartmentEntity("d", "部门");
    UserEntity user = new UserEntity("u", "existing-hash", "用户", department, true);
    RoleEntity role = new RoleEntity("r", "角色");
    PermissionEntity permission = permission("p", MENU);
    ApiResourceEntity api = new ApiResourceEntity(system, "GET", "/__t02__/sample");
    user.assignRole(role);
    user.assignRole(role);
    role.grantPermission(permission);
    role.grantPermission(permission);
    assertEquals(1, user.getRoles().size());
    assertEquals(1, role.getPermissions().size());
    assertThrows(UnsupportedOperationException.class, () -> user.getRoles().clear());
    assertThrows(UnsupportedOperationException.class, () -> role.getPermissions().clear());
    assertThrows(UnsupportedOperationException.class, () -> permission.getApis().add(api));
    assertThrows(
        UnsupportedOperationException.class, () -> permission.getChildren().add(permission));
    user.removeRole(role);
    role.revokePermission(permission);
    assertTrue(user.getRoles().isEmpty());
    assertTrue(role.getPermissions().isEmpty());
  }
}
