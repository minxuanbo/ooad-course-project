package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.DeletionContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 在隔离库分别验证自定义角色的持有、委派、继承、权限和约束引用。 */
class R21RoleDeletionContractTest extends DeletionContractFixture {
  private static final String ROLES = "/api/roles/";
  private static final String CUSTOM = ROLES + "4";

  /** 数据库拒绝删除时，调用方收到稳定冲突码，原角色可以继续使用。 */
  @Test
  @DisplayName("TC-R21 删除角色遇到数据库引用冲突时保留角色")
  void R21_deleteConflictKeepsRole() {
    String admin = token(1);
    rejectDeleteConflict("roles", CUSTOM, admin);
    assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE id=4", Integer.class));
  }

  /** 启用状态无关，只有不承担任何职责的自定义角色允许删除。 */
  @Test
  @DisplayName("TC-R21 删除空角色后再次删除返回不存在，停用的空角色也可删除")
  void R21_deleteUnreferencedCustomRole() {
    String admin = token(1);
    deleted(CUSTOM, admin);
    rejected(CUSTOM, admin, 404, "RESOURCE_NOT_FOUND");
    fixtureData().role(5L, "custom", "重建", "GLOBAL_CUSTOM", null, null, null);
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=5");
    deleted(ROLES + "5", admin);
    assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE id IN (4,5)", Integer.class));
  }

  /** 保留预置角色和部门角色的归属，不允许通过编辑权限代替删除授权。 */
  @Test
  @DisplayName("TC-R21 内置、预置和归属部门的角色禁止删除，删除独立授权")
  void R21_protectReservedAndOwnedRoles() {
    String admin = token(1);
    fixtureData().role(5L, "preset", "预置", "APPLICATION_PRESET", null, null, 2L);
    fixtureData().role(6L, "owned", "历史归属", "DEPARTMENT_CUSTOM", null, 2L, null);
    rejected(ROLES + "1", admin, 409, "ROLE_PROTECTED");
    rejected(ROLES + "5", admin, 409, "ROLE_PROTECTED");
    rejected(ROLES + "6", admin, 409, "ROLE_IN_USE");
    checkAccess(id -> ROLES + id, 4, "rbac.roles.delete");
    assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM roles", Integer.class));
  }

  /** 即使停用或保存的是拒绝配置，仍然不能借删除角色移除现有关系。 */
  @Test
  @DisplayName("TC-R21 部门委派、权限和员工持有分别阻止删除，清理引用后可删")
  void R21_rejectDepartmentPermissionOrHolder() {
    String admin = token(1);
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=4");
    for (boolean allowed : new boolean[] {true, false}) {
      jdbc.update("INSERT INTO role_department_rules VALUES(4,2,?)", allowed);
      assertTrue(rejected(CUSTOM, admin, 409, "ROLE_IN_USE").contains("部门"));
      assertEquals(1, jdbc.update("DELETE FROM role_department_rules WHERE role_id=4"));
    }
    jdbc.update("INSERT INTO role_permissions VALUES(4,999)");
    fixtureData().rolePermissions(4);
    assertTrue(rejected(CUSTOM, admin, 409, "ROLE_IN_USE").contains("权限"));
    assertEquals(1, jdbc.update("DELETE FROM role_permissions WHERE role_id=4"));
    fixtureData().rolePermissions(4);
    jdbc.update("INSERT INTO user_roles VALUES(4,4)");
    fixtureData().userRoles(4);
    assertTrue(rejected(CUSTOM, admin, 409, "ROLE_IN_USE").contains("员工"));
    assertEquals(1, jdbc.update("DELETE FROM user_roles WHERE role_id=4"));
    fixtureData().userRoles(4);
    deleted(CUSTOM, admin);
  }

  /** 两个方向的继承和规则成员都要检查，不能顺带移除父子关系。 */
  @Test
  @DisplayName("TC-R21 作为父角色、子角色或约束成员均不可删除")
  void R21_rejectHierarchyAndConstraint() {
    String admin = token(1);
    fixtureData().role(5L, "second", "第二个角色", "GLOBAL_CUSTOM", null, null, null);
    jdbc.update("INSERT INTO role_inheritance VALUES(4,5)");
    try {
      for (long id : new long[] {4L, 5L}) {
        assertTrue(rejected(ROLES + id, admin, 409, "ROLE_IN_USE").contains("继承"));
      }
    } finally {
      assertEquals(1, jdbc.update("DELETE FROM role_inheritance WHERE role_id=4"));
    }
    jdbc.update("INSERT INTO role_constraints(id,name,relation_kind,rule_type)"
        + " VALUES(11,'角色互斥','USER_ROLE','MUTEX')");
    jdbc.update("INSERT INTO role_constraint_roles VALUES(11,4,0),(11,5,0)");
    assertTrue(rejected(CUSTOM, admin, 409, "ROLE_IN_USE").contains("约束"));
    assertEquals(2, jdbc.queryForObject(
        "SELECT COUNT(*) FROM role_constraint_roles WHERE constraint_id=11", Integer.class));
  }

  /** 拦截数据库中的异常权限签名，防止通过删除抹去不一致的事实。 */
  @Test
  @DisplayName("TC-R21 权限签名校验失败或保底检查失败时均保留原角色")
  void R21_abortDeletionOnIntegrityFailure() {
    String admin = token(1);
    jdbc.update("UPDATE roles SET permissions_signature='invalid' WHERE id=4");
    rejected(CUSTOM, admin, 500, "PERSONNEL_DATA_INVALID");
    fixtureData().rolePermissions(4);
    revokeAdminPermission("rbac.users.read");
    rejected(CUSTOM, admin, 409, "LAST_ADMIN_REQUIRED");
    assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE id=4", Integer.class));
  }
}
