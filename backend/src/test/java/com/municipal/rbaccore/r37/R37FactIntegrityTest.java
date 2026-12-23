package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 使用虚构数据验证完整性保护覆盖资料和两类直接关联。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    properties = "spring.config.name=application-core-runtime-test")
@ActiveProfiles("core-http-test")
@Transactional
class R37FactIntegrityTest {
  @Autowired
  RoleJpaRepository roles;

  @Autowired
  UserJpaRepository users;

  @Autowired
  DepartmentJpaRepository departments;

  @Autowired
  PasswordEncoder passwords;

  @Autowired
  JdbcTemplate jdbc;

  @Autowired
  EntityManager entities;

  /** 数据库中的启用状态需与保存时认证的人员事实一致。 */
  @Test
  @DisplayName("TC-R37 人员资料修改后拒绝读取")
  void R37_RejectsModifiedPersonnelFact() {
    UserEntity user = createUser();
    assertEquals(1, jdbc.update("UPDATE users SET enabled=FALSE WHERE id=?", user.getId()));
    entities.clear();

    BusinessException failure = assertThrows(BusinessException.class, () -> users.findById(user.getId()));
    assertEquals("PERSONNEL_DATA_INVALID", failure.getCode());
  }

  /** 即使删除的是最后一条关联，当前空集合也不能替代已认证集合。 */
  @Test
  @DisplayName("TC-R37 检测直接用户角色关系删除")
  void R37_RejectsDeletedUserRole() {
    RoleEntity role = roles.save(new RoleEntity("r38-role", "虚构角色"));
    UserEntity user = createUser();
    user.assignRole(role);
    users.saveAndFlush(user);
    assertEquals(1, jdbc.update("DELETE FROM user_roles WHERE user_id=? AND role_id=?",
        user.getId(), role.getId()));
    entities.clear();

    BusinessException failure = assertThrows(BusinessException.class,
        () -> users.findById(user.getId()).orElseThrow().getRoles());
    assertEquals("PERSONNEL_DATA_INVALID", failure.getCode());
  }

  /** 角色的直接权限集合本身必须认证，不能只签各自仍存在的行。 */
  @Test
  @DisplayName("TC-R37 检测直接角色权限关系删除")
  void R37_RejectsDeletedRolePermission() {
    ApplicationSystemEntity application = new ApplicationSystemEntity("r38-app", "虚构应用");
    entities.persist(application);
    PermissionEntity permission = new PermissionEntity(application, "r38-read", "虚构权限",
        PermissionType.MENU);
    entities.persist(permission);
    RoleEntity role = roles.save(new RoleEntity("r38-role", "虚构角色"));
    role.grantPermission(permission);
    roles.saveAndFlush(role);
    assertEquals(1, jdbc.update("DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        role.getId(), permission.getId()));
    entities.clear();

    BusinessException failure = assertThrows(BusinessException.class,
        () -> roles.findById(role.getId()).orElseThrow().getPermissions());
    assertEquals("PERSONNEL_DATA_INVALID", failure.getCode());
  }

  /** 按生产仓储保存具备虚构工号和口令的初始人员。 */
  private UserEntity createUser() {
    DepartmentEntity department = departments.save(new DepartmentEntity("r38-unit", "虚构部门"));
    return users.saveAndFlush(new UserEntity(
        "r38-employee", passwords.encode("r38-test-password"), "虚构验收人员", department, true));
  }
}
