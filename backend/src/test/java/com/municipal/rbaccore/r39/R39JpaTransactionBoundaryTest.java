package com.municipal.rbaccore.r39;

import com.municipal.rbaccore.shared.ModelDatabaseFixture;
import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 在模型专库中校验外键和事务回滚。 */
class R39JpaTransactionBoundaryTest extends ModelDatabaseFixture {

  /** 提供核心字段重复的非法记录，验证数据库唯一约束。 */
  static Stream<String> duplicateRows() {
    String system = "(SELECT id FROM systems WHERE code='rbac-core')";
    String department = "(SELECT id FROM departments WHERE code='root')";
    return Stream.of(
        "INSERT INTO departments(code,name) VALUES('root','重复编码')",
        "INSERT INTO roles(code,name,enabled,permissions_signature) VALUES('role-a','重复编码',1,'fixture')",
        "INSERT INTO systems(code,name,enabled) VALUES('rbac-core','重复编码',1)",
        "INSERT INTO users(username,password_hash,name,department_id,enabled,info_signature,roles_signature)"
            + " VALUES('user-1','hash','重复工号',"
            + department
            + ",1,'fixture','fixture')",
        "INSERT INTO users(username,phone_lookup,password_hash,name,department_id,enabled,info_signature,roles_signature)"
            + " VALUES('different-user',(SELECT phone_lookup FROM users u WHERE u.username='user-1'),'hash','重复手机号',"
            + department
            + ",1,'fixture','fixture')",
        "INSERT INTO permissions(system_id,code,name,type,enabled)"
            + " VALUES("
            + system
            + ",'menu','重复系统权限','MENU',1)",
        "INSERT INTO api_resources(system_id,http_method,path_template,enabled)"
            + " VALUES("
            + system
            + ",'GET','/__t02__/people/{id}',1)");
  }

  /** 工号、非空手机号、角色和系统内资源编码由数据库兜底唯一性。 */
  @ParameterizedTest
  @MethodSource("duplicateRows")
  @org.junit.jupiter.api.DisplayName("TC-R39 工号、非空手机号、角色和系统内资源编码由数据库兜底唯一性。")
  void R39_RequiredUniquenessIsEnforcedByMySql(String sql) {

    sample();

    sqlError(1062, sql);
  }

  /** 提供引用不存在目标的记录，验证数据库外键约束。 */
  static Stream<String> missingReferences() {
    String system = "(SELECT id FROM systems WHERE code='rbac-core')";
    String role = "(SELECT id FROM roles WHERE code='role-a')";
    String user = "(SELECT id FROM users WHERE username='user-1')";
    String permission = "(SELECT id FROM permissions WHERE code='menu')";
    String api = "(SELECT id FROM api_resources LIMIT 1)";
    return Stream.of(
        "INSERT INTO departments(code,name,parent_id) VALUES('bad-parent','无效上级',-1)",
        "INSERT INTO users(username,password_hash,name,department_id,enabled,info_signature,roles_signature)"
            + " VALUES('bad-dept','hash','无效部门',-1,1,'fixture','fixture')",
        "INSERT INTO permissions(system_id,code,name,type,enabled)"
            + " VALUES(-1,'bad-system','无效系统','MENU',1)",
        "INSERT INTO permissions(system_id,parent_id,code,name,type,enabled)"
            + " VALUES("
            + system
            + ",-1,'bad-parent','无效上级','MENU',1)",
        "INSERT INTO api_resources(system_id,http_method,path_template,enabled)"
            + " VALUES(-1,'GET','/bad-system',1)",
        "INSERT INTO user_roles(user_id,role_id) VALUES(-1," + role + ")",
        "INSERT INTO user_roles(user_id,role_id) VALUES(" + user + ",-1)",
        "INSERT INTO role_permissions(role_id,permission_id) VALUES(-1," + permission + ")",
        "INSERT INTO role_permissions(role_id,permission_id) VALUES(" + role + ",-1)",
        "INSERT INTO permission_apis(permission_id,api_id) VALUES(-1," + api + ")",
        "INSERT INTO permission_apis(permission_id,api_id) VALUES(" + permission + ",-1)");
  }

  /** 核心关系引用不存在目标时由MySQL拒绝并回滚。 */
  @ParameterizedTest
  @MethodSource("missingReferences")
  @org.junit.jupiter.api.DisplayName("TC-R39 核心关系引用不存在目标时由MySQL拒绝并回滚。")
  void R39_NecessaryForeignKeysRejectMissingTargets(String sql) {

    sample();

    sqlError(1452, sql);
  }

  /** R39 人员部门及资源系统不可空，由真实数据库拒绝非法引用。 */
  @org.junit.jupiter.api.DisplayName("TC-R39 必需的部门和应用关联不能为空")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "INSERT INTO users(username,password_hash,name,department_id,enabled,info_signature,roles_signature)"
            + " VALUES('missing','hash','无部门',NULL,1,'fixture','fixture')",
        "INSERT INTO permissions(system_id,code,name,type,enabled)"
            + " VALUES(NULL,'missing','无系统','MENU',1)",
        "INSERT INTO api_resources(system_id,http_method,path_template,enabled)"
            + " VALUES(NULL,'GET','/missing',1)"
      })
  void R39_MandatoryDepartmentAndSystemCannotBeNull(String sql) {

    sqlError(1048, sql);
  }

  /** 重载后的树和映射仍执行局部约束，移动后正反向关联保持一致。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R39 重载后的树和映射仍执行局部约束，移动后正反向关联保持一致。")
  void R39_LoadedTreesAndMappingsRejectInvalidMutationsAndRemainConsistentAfterMoves() {
    Sample sample = sample();
    ApplicationSystemEntity second =
        systems.saveAndFlush(new ApplicationSystemEntity("other-system", "其他系统"));
    ApiResourceEntity external =
        apis.saveAndFlush(new ApiResourceEntity(second, "GET", "/__t02__/other"));
    em.clear();
    PermissionEntity menu = permissions.findById(sample.menu().getId()).orElseThrow();
    PermissionEntity read = permissions.findById(sample.read().getId()).orElseThrow();
    PermissionEntity other = permissions.findById(sample.other().getId()).orElseThrow();
    DepartmentEntity root = departments.findById(sample.root().getId()).orElseThrow();
    DepartmentEntity child = departments.findById(sample.child().getId()).orElseThrow();
    assertThrows(IllegalArgumentException.class, () -> root.moveTo(child));
    assertThrows(IllegalArgumentException.class, () -> menu.changeType(BUTTON));
    assertThrows(IllegalArgumentException.class, () -> menu.moveTo(menu));
    read.mapApi(apis.getReferenceById(sample.api().getId()));
    assertThrows(
        IllegalArgumentException.class, () -> read.mapApi(apis.getReferenceById(external.getId())));
    read.moveTo(other);
    menu.changeType(BUTTON);
    assertThrows(IllegalArgumentException.class, () -> other.changeType(BUTTON));
    permissions.saveAndFlush(read);
    em.clear();
    assertNull(departments.findById(root.getId()).orElseThrow().getParent());
    assertEquals(
        root.getId(), departments.findById(child.getId()).orElseThrow().getParent().getId());
    PermissionEntity reloaded = permissions.findById(read.getId()).orElseThrow();
    assertEquals(other.getId(), reloaded.getParent().getId());
    assertEquals(1, reloaded.getApis().size());
    assertEquals(BUTTON, permissions.findById(menu.getId()).orElseThrow().getType());
    assertTrue(permissions.findById(menu.getId()).orElseThrow().getChildren().isEmpty());
    assertEquals(1, permissions.findById(other.getId()).orElseThrow().getChildren().size());
  }

  /** 持久化数据约束失败必须回滚事务内此前已经执行的写入。 */
  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  @org.junit.jupiter.api.DisplayName("TC-R39 持久化数据约束失败必须回滚事务内此前已经执行的写入。")
  void R39_DataConstraintFailureRollsBackEarlierJpaWrites() {
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    long before = departments.count();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            transaction.executeWithoutResult(
                status -> {
                  DepartmentEntity root =
                      departments.saveAndFlush(new DepartmentEntity("rollback-root", "回滚根"));
                  DepartmentEntity child = new DepartmentEntity("rollback-child", "回滚子");
                  child.moveTo(root);
                  departments.saveAndFlush(child);
                  root.moveTo(child);
                }));
    assertEquals(before, departments.count());
  }

  /** 分别保存各对象状态，确认启停不隐式级联改变其他对象。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R39 分别保存各对象状态，确认启停不隐式级联改变其他对象。")
  void R39_SystemsRolesApisAndUsersKeepTheirOwnEnabledState() {
    Sample sample = sample();
    sample.system().setEnabled(false);
    sample.firstRole().setEnabled(false);
    sample.read().setEnabled(false);
    sample.api().setEnabled(false);
    sample.user().setEnabled(false);
    sample.user().moveTo(sample.root());
    users.saveAndFlush(sample.user());
    em.clear();
    assertFalse(systems.findById(sample.system().getId()).orElseThrow().isEnabled());
    assertFalse(roles.findById(sample.firstRole().getId()).orElseThrow().isEnabled());
    assertFalse(permissions.findById(sample.read().getId()).orElseThrow().isEnabled());
    assertFalse(apis.findById(sample.api().getId()).orElseThrow().isEnabled());
    UserEntity user = users.findById(sample.user().getId()).orElseThrow();
    assertFalse(user.isEnabled());
    assertEquals(sample.root().getId(), user.getDepartment().getId());
  }
}
