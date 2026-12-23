package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ImportSourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ImportSourceJpaRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** 导入保留的原始人员行同样包含受保护资料。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    properties = "spring.config.name=application-core-runtime-test")
@ActiveProfiles("core-http-test")
@Transactional
class R37SourceProtectionTest {
  @Autowired
  private ImportSourceJpaRepository sources;

  @Autowired
  EntityManager entities;

  @Autowired
  PasswordEncoder passwords;

  @Autowired
  JdbcTemplate jdbc;

  /** 导入回读验证所需原件列可恢复，身份数据在来源表内不以明文存储。 */
  @Test
  @DisplayName("TC-R37 导入原始行中的姓名和手机号加密存储")
  void R37_SourceDoesNotStorePlaintextDuplicate() {
    String name = "虚构来源姓名";
    String phone = "00098765432";
    String original = "[\"虚构来源姓名\",\"r38-source\",\"虚构部门\",\"\",\"\",\"00098765432\"]";
    DepartmentEntity department = new DepartmentEntity("r38-source-unit", "虚构部门");
    entities.persist(department);
    UserEntity user = new UserEntity(
        "r38-source", passwords.encode("r38-test-password"), name, department, true);
    user.updateProfile(phone, null);
    entities.persist(user);
    ImportSourceEntity source = ImportSourceEntity.employee(
        "r38-source", 1, "fixture", original, user);
    sources.saveAndFlush(source);

    String stored = jdbc.queryForObject("SELECT source_json FROM import_sources WHERE id=?",
        String.class, source.getId());
    assertFalse(stored.contains(name));
    assertFalse(stored.contains(phone));
    entities.clear();
    assertEquals(original, entities.find(ImportSourceEntity.class, source.getId()).getSourceJson());
  }
}
