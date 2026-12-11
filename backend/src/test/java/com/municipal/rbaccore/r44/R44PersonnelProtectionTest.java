package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 在按生产 DDL 初始化的 MySQL 中验证人员资料的存储约定。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    properties = "spring.config.name=application-core-runtime-test")
@ActiveProfiles("core-http-test")
class R44PersonnelProtectionTest {
  private static final String NAME = "虚构验收人员";
  private static final String PHONE = "00012345678";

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

  /** 应用读回姓名与电话，直接读数据库只能取得加密数据。 */
  @Test
  @Transactional
  @DisplayName("TC-R44 新建人员姓名和手机号加密存储")
  void R44_ContactFieldsAreEncryptedAtRest() {
    DepartmentEntity department = departments.save(new DepartmentEntity("r44-unit", "虚构部门"));
    UserEntity user = new UserEntity("r44-employee", passwords.encode("r44-test-password"),
        NAME, department, true);
    user.updateProfile(PHONE, null);
    long id = users.saveAndFlush(user).getId();

    assertNotEquals(NAME,
        jdbc.queryForObject("SELECT name FROM users WHERE id=?", String.class, id));
    assertNotEquals(PHONE,
        jdbc.queryForObject("SELECT phone FROM users WHERE id=?", String.class, id));
    entities.clear();
    UserEntity person = users.findById(id).orElseThrow();
    assertEquals(id, users.findByUsernameOrPhone(PHONE, PHONE).getFirst().getId());
    assertEquals(NAME, person.getName());
    assertEquals(PHONE, person.getPhone());
  }
}
