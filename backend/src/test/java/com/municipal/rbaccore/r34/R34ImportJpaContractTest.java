package com.municipal.rbaccore.r34;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.config.ImportStrategySelector;
import com.municipal.rbaccore.infrastructure.excel.SourceCellsJson;
import com.municipal.rbaccore.infrastructure.excel.WorkbookImportPlanner;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ImportSourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ImportSourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.infrastructure.security.BCryptPasswordHashing;
import com.municipal.rbaccore.service.port.error.ImportException;
import com.municipal.rbaccore.service.port.importing.BootstrapCredentials;
import com.municipal.rbaccore.service.port.importing.ImportPlan;
import com.municipal.rbaccore.service.port.importing.ImportReport;
import com.municipal.rbaccore.service.port.importing.ImportUseCase;
import com.municipal.rbaccore.shared.ProtectedFixtureData;
import com.municipal.rbaccore.shared.TestProjectPaths;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.r2dbc.R2dbcAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

/** 以真实隔离 MySQL 核对原始文件导入、完整来源和回滚。 */
@SpringBootTest(
    classes = R34ImportJpaContractTest.ImportTestConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.config.name=application-core-import-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R34ImportJpaContractTest {
  /** 显式选择新模型及导入支撑，不扫描旧产品初始化器、触发器或Controller。 */
  @Configuration(proxyBeanMethods = false)
  @EnableAutoConfiguration(exclude = R2dbcAutoConfiguration.class)
  @EntityScan(basePackageClasses = {DepartmentEntity.class, ImportSourceEntity.class})
  @EnableJpaRepositories(
      basePackageClasses = {DepartmentJpaRepository.class, ImportSourceJpaRepository.class})
  @Import({ImportStrategySelector.class, SourceCellsJson.class, BCryptPasswordHashing.class,
      PersonnelProtection.class})
  static class ImportTestConfiguration {
    /** 建表脚本只允许T03专用本机测试库，先于数据源创建执行。 */
    @Bean
    static BeanFactoryPostProcessor databaseGuard(Environment environment) {
      Assert.isTrue(
          environment
              .getRequiredProperty("spring.datasource.url")
              .matches(
                  "jdbc:mysql://(?:127\\.0\\.0\\.1|localhost):[0-9]{1,5}/rbac_core_t03_test(?:\\?.*)?"),
          "导入测试只允许本机独立库rbac_core_t03_test");
      return beanFactory -> {};
    }

    /** 测试降低计算成本，生产配置保持BCrypt默认强度。 */
    @Bean
    PasswordEncoder passwordEncoder() {
      return new BCryptPasswordEncoder(4);
    }

    /** 原表解析与生产使用同一个实现。 */
    @Bean
    WorkbookImportPlanner planner() {
      return new WorkbookImportPlanner();
    }
  }

  @Autowired
  ImportUseCase service;
  @Autowired
  UserJpaRepository users;
  @Autowired
  DepartmentJpaRepository departments;
  @Autowired
  RoleJpaRepository roles;
  @Autowired
  ImportSourceJpaRepository sources;
  @Autowired
  JdbcTemplate jdbc;
  @Autowired
  PersonnelProtection protection;
  @Autowired
  PlatformTransactionManager transactionManager;
  @Autowired
  PasswordEncoder encoder;
  @PersistenceContext
  EntityManager entityManager;

  private static final BootstrapCredentials CREDENTIALS =
      new BootstrapCredentials("test-employee-password", "test-admin-password", "admin");

  /** 来源表不可读取时返回导入数据库错误，不误判为空库并开始重建。 */
  @Test
  @DisplayName("TC-R34 来源读取数据库故障失败关闭且不生成账号")
  void R34_SourceDatabaseReadFailureDoesNotInitialize() {
    jdbc.execute("RENAME TABLE import_sources TO r03_held_import_sources");
    try {
      assertEquals(
          "IMPORT_DATABASE_ERROR",
          assertThrows(
                  ImportException.class,
                  () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
              .getCode());
      assertEquals(0, users.count());
      assertEquals(0, departments.count());
    } finally {
      jdbc.execute("RENAME TABLE r03_held_import_sources TO import_sources");
    }
  }

  /** 缺少初始化输入不得开始文件读取或写入；两套实现遵循同一配置错误协议。 */
  @Test
  @DisplayName("TC-R34 缺少初始化凭据时不创建任何组织或账号")
  void R34_RejectsMissingCredentialsBeforeWriting() {
    assertEquals(
        "BOOTSTRAP_CONFIG_INVALID",
        assertThrows(
                ImportException.class,
                () -> service.importDirectory(TestProjectPaths.sources(), null))
            .getCode());
    assertEquals(0, users.count());
    assertEquals(0, departments.count());
    assertEquals(0, sources.count());
  }

  /** 真实数据库中的来源摘要、源行、目标账号及父级漂移不能被重复导入修补。 */
  @Test
  @DisplayName("TC-R34 重复导入逐项拒绝来源摘要、行号、目标账号及组织层级漂移")
  void R34_RejectsEachPersistedSourceDrift() {
    service.importDirectory(TestProjectPaths.sources(), CREDENTIALS);
    assertRejectedMutation(
        "UPDATE import_sources SET file_sha256=REPEAT('a',64) WHERE source_type='EMPLOYEE' AND"
            + " source_key='SG000001'",
        "SOURCE_CHANGED");
    assertRejectedMutation(
        "UPDATE import_sources SET source_row=999999 WHERE source_type='EMPLOYEE' AND"
            + " source_key='SG000001'",
        "SOURCE_CHANGED");
    assertRejectedMutation(
        "UPDATE import_sources SET source_json='" + protection.encrypt("personnel-source", "not-json") + "' WHERE source_type='EMPLOYEE' AND"
            + " source_key='SG000001'",
        "SOURCE_CHANGED");
    assertRejectedMutation(
        () -> renameFixtureUser("SG000001", "renamed-employee"), "SOURCE_CHANGED");
    assertRejectedMutation(
        () -> renameFixtureUser("admin", "renamed-administrator"), "SOURCE_CHANGED");
    assertRejectedMutation(
        "UPDATE import_sources SET department_id=(SELECT id FROM departments WHERE code<>(SELECT"
            + " code FROM departments WHERE parent_id IS NULL) ORDER BY id LIMIT 1) WHERE"
            + " source_type='ORGANIZATION' AND source_key='总公司'",
        "SOURCE_CHANGED");
    Long root =
        jdbc.queryForObject("SELECT id FROM departments WHERE parent_id IS NULL", Long.class);
    Long nested =
        jdbc.queryForObject(
            "SELECT id FROM departments WHERE parent_id IS NOT NULL AND parent_id<>? ORDER BY id"
                + " LIMIT 1",
            Long.class,
            root);
    assertRejectedMutation(
        "UPDATE departments SET parent_id=" + root + " WHERE id=" + nested, "TARGET_TREE_CHANGED");
    assertEquals(10001, users.count());
    assertEquals(10112, sources.count());
  }

  /** 仅清理本测试守卫允许的专库，清理顺序遵守外键，不关闭约束。 */
  @BeforeEach
  void R03_ResetIsolatedTestDatabase() {
    for (String table :
        List.of(
            "import_sources",
            "user_roles",
            "role_permissions",
            "permission_apis",
            "users",
            "roles",
            "permissions",
            "api_resources",
            "systems")) {
      jdbc.update("DELETE FROM " + table);
    }
    jdbc.update("UPDATE departments SET parent_id=NULL");
    jdbc.update("DELETE FROM departments");
  }

  /** JPA结构校验不检查排序规则，导入前必须另行验证实际登录字段比较语义。 */
  @Test
  @DisplayName("TC-R34 拒绝实际数据库中不一致的登录字段排序规则")
  void R34_RejectsUnexpectedLoginColumnCollation() {
    jdbc.execute(
        "ALTER TABLE users MODIFY username VARCHAR(100) COLLATE utf8mb4_0900_ai_ci NOT NULL");
    try {
      assertEquals(
          "IMPORT_DATABASE_UNSAFE",
          assertThrows(
                  ImportException.class,
                  () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
              .getCode());
      assertEquals(0, users.count());
      assertEquals(0, departments.count());
    } finally {
      jdbc.execute(
          "ALTER TABLE users MODIFY username VARCHAR(100) COLLATE utf8mb4_0900_bin NOT NULL");
    }
  }

  /** 不能把没有原始来源映射的已有数据自动认领成原始员工。 */
  @Test
  @DisplayName("TC-R34 首次初始化拒绝混入无来源的已有目标数据")
  void R34_RejectsUnmappedExistingData() {
    departments.save(new DepartmentEntity("unmapped", "无来源部门"));
    assertEquals(
        "TARGET_NOT_EMPTY",
        assertThrows(
                ImportException.class,
                () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
            .getCode());
    assertEquals(1, departments.count());
    assertEquals(0, users.count());
    assertEquals(0, sources.count());
  }

  /** 非唯一性数据库错误同样在Service处翻译并回滚已写入的部门。 */
  @Test
  @DisplayName("TC-R34 非唯一约束数据库失败也整体回滚并返回稳定错误码")
  void R34_TranslatesDatabaseFailureAndRollsBack() {
    jdbc.execute(
        "CREATE TRIGGER t03_unavailable BEFORE INSERT ON users FOR EACH ROW "
            + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='T03 test database failure'");
    try {
      assertEquals(
          "IMPORT_DATABASE_ERROR",
          assertThrows(
                  ImportException.class,
                  () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
              .getCode());
      assertEquals(0, users.count());
      assertEquals(0, departments.count());
      assertEquals(0, sources.count());
    } finally {
      jdbc.execute("DROP TRIGGER t03_unavailable");
    }
  }

  /** 数据库中应建立110个目标部门和10001个无角色账号。 */
  @Test
  @DisplayName("TC-R34 MySQL全量导入110个目标部门、10000名员工和独立管理员")
  void R34_ImportsCompletePopulationIntoMySql() throws Exception {
    jdbc.execute(
        "CREATE TRIGGER t03_fail_import BEFORE INSERT ON users FOR EACH ROW "
            + "BEGIN IF NEW.username='SG000005' THEN SIGNAL SQLSTATE '23000' "
            + "SET MYSQL_ERRNO=1062,MESSAGE_TEXT='T03 forced constraint failure'; END IF; END");
    try {
      ImportException failure =
          assertThrows(
              ImportException.class,
              () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS));
      assertEquals("DATA_CONFLICT", failure.getCode());
      assertEquals(0, users.count());
      assertEquals(0, departments.count());
      assertEquals(0, sources.count());
    } finally {
      jdbc.execute("DROP TRIGGER t03_fail_import");
    }

    ImportReport report = service.importDirectory(TestProjectPaths.sources(), CREDENTIALS);
    assertEquals(111, report.sourceOrganizations());
    assertEquals(110, report.targetOrganizations());
    assertEquals(10000, report.employees());
    assertEquals(10001, report.createdUsers());
    assertNotNull(report.adminId());
    assertEquals(110, departments.count());
    assertEquals(10001, users.count());
    assertEquals(10112, sources.count());
    assertEquals(0, roles.count());
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM user_roles", Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM departments WHERE parent_id IS NULL", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject("SELECT count(*) FROM departments WHERE name='公司领导'", Integer.class));
    assertEquals(
        11,
        jdbc.queryForObject(
            "SELECT count(*) FROM users u JOIN departments d ON d.id=u.department_id "
                + "WHERE d.name='总公司'",
            Integer.class));
    assertEquals(
        19,
        jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_schema=DATABASE()",
            Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
                + "AND table_name='users' AND column_name='employee_no'",
            Integer.class));
    verifyAllSourceMappings();

    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              UserEntity user = users.findByUsernameOrPhone("SG000211", "SG000211").getFirst();
              RoleEntity role = roles.save(new RoleEntity("t03-manual-role", "后续人工授权样例"));
              user.assignRole(role);
              user.setEnabled(false);
              user.updateProfile("00000000001", "后续调整岗位");
              user.moveTo(users.findById(report.adminId()).orElseThrow().getDepartment());
            });
    String unchangedHash =
        jdbc.queryForObject(
            "SELECT password_hash FROM users WHERE username='SG000211'", String.class);
    Long renamed =
        jdbc.queryForObject(
            "SELECT id FROM departments WHERE parent_id IS NOT NULL ORDER BY id LIMIT 1",
            Long.class);
    jdbc.update("UPDATE departments SET name='后续已改名部门' WHERE id=?", renamed);
    jdbc.update(
        "INSERT INTO departments(code,name,parent_id,type,deleted) SELECT"
            + " 't03-later','后续删除的项目',id,'PROJECT',1 FROM departments WHERE parent_id IS NULL");
    ImportReport rerun =
        service.importDirectory(
            TestProjectPaths.sources(),
            new BootstrapCredentials("changed-employee-config", "changed-admin-config", "admin"));
    assertEquals(0, rerun.createdUsers());
    assertEquals(10001, rerun.existingUsers());
    assertEquals(10112, sources.count());
    assertEquals(
        "后续已改名部门",
        jdbc.queryForObject("SELECT name FROM departments WHERE id=?", String.class, renamed));
    assertEquals(
        true,
        jdbc.queryForObject(
            "SELECT deleted FROM departments WHERE code='t03-later'", Boolean.class));
    assertEquals(
        unchangedHash,
        jdbc.queryForObject(
            "SELECT password_hash FROM users WHERE username='SG000211'", String.class));
    assertEquals(
        "00000000001",
        protection.decrypt("personnel-phone",
            jdbc.queryForObject("SELECT phone FROM users WHERE username='SG000211'", String.class)));
    assertEquals(
        false,
        jdbc.queryForObject("SELECT enabled FROM users WHERE username='SG000211'", Boolean.class));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM user_roles", Integer.class));
    assertEquals(
        "总公司",
        jdbc.queryForObject(
            "SELECT d.name FROM departments d JOIN users u ON u.department_id=d.id "
                + "WHERE u.username='SG000211'",
            String.class));

    assertRejectedMutation(
        "UPDATE import_sources SET source_json='" + protection.encrypt("personnel-source", "[]") + "' WHERE source_type='EMPLOYEE' "
            + "AND source_key='SG000001'",
        "SOURCE_CHANGED");
    assertRejectedMutation(
        "DELETE FROM import_sources WHERE source_type='EMPLOYEE' " + "AND source_key='SG000001'",
        "SOURCE_MAPPING_INCOMPLETE");
    assertRejectedMutation(
        "UPDATE departments SET code='t03-changed-code' WHERE name='总公司'", "TARGET_TREE_CHANGED");
    assertEquals(
        "SOURCE_MAPPING_INCOMPLETE",
        assertThrows(
                ImportException.class,
                () ->
                    service.importDirectory(
                        TestProjectPaths.sources(),
                        new BootstrapCredentials(
                            "test-employee-password", "test-admin-password", "different-admin")))
            .getCode());

    // 跨用户标识冲突不受单列唯一索引覆盖，重复导入必须再次拒绝。
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              UserEntity conflicting =
                  new UserEntity(
                      "t03-conflicting-user",
                      encoder.encode("test-only"),
                      "冲突夹具",
                      users.findById(report.adminId()).orElseThrow().getDepartment(),
                      true);
              conflicting.updateProfile("SG000001", "测试岗位");
              users.save(conflicting);
            });
    assertEquals(
        "IDENTIFIER_CONFLICT",
        assertThrows(
                ImportException.class,
                () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
            .getCode());
    assertEquals(10002, users.count());
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM user_roles", Integer.class));
  }

  /** 来源原件均完整时仍拒绝无碰撞的额外账号，不删除或自动认领。 */
  @Test
  @DisplayName("TC-R34 完整来源存在时重复导入仍拒绝额外的无来源账号")
  void R34_RejectsAdditionalAccountWithoutSource() {
    ImportReport first = service.importDirectory(TestProjectPaths.sources(), CREDENTIALS);
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              UserEntity additional =
                  new UserEntity(
                      "r03-unmapped-extra",
                      encoder.encode("test-only"),
                      "无来源测试账号",
                      users.findById(first.adminId()).orElseThrow().getDepartment(),
                      true);
              users.save(additional);
            });
    assertEquals(
        "SOURCE_MAPPING_INCOMPLETE",
        assertThrows(
                ImportException.class,
                () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
            .getCode());
    assertEquals(10002, users.count());
    assertEquals(10112, sources.count());
    assertEquals(0, roles.count());
  }

  /** 修改受保护夹具的工号，以便继续核对来源映射的独立拒绝行为。 */
  private void renameFixtureUser(String originalUsername, String updatedUsername) {
    long id = jdbc.queryForObject(
        "SELECT id FROM users WHERE username=?", Long.class, originalUsername);
    new ProtectedFixtureData(jdbc, protection).username(id, updatedUsername);
  }

  /** 模拟单条 SQL 造成的来源漂移。 */
  private void assertRejectedMutation(String sql, String expectedCode) {
    assertRejectedMutation(() -> jdbc.update(sql), expectedCode);
  }

  /** 模拟损坏后调用真实导入 Service，检查拒绝并回滚样例损坏，保持后续断言独立。 */
  private void assertRejectedMutation(Runnable mutation, String expectedCode) {
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              mutation.run();
              assertEquals(
                  expectedCode,
                  assertThrows(
                          ImportException.class,
                          () -> service.importDirectory(TestProjectPaths.sources(), CREDENTIALS))
                      .getCode());
              status.setRollbackOnly();
            });
  }

  /** 对全部人员、组织来源逐条读回，而非只信任导入返回的计数。 */
  private void verifyAllSourceMappings() throws Exception {
    ImportPlan plan = new WorkbookImportPlanner().read(TestProjectPaths.sources());
    Map<String, ImportPlan.Employee> expected =
        plan.employees().stream()
            .collect(Collectors.toMap(person -> person.username().trim(), Function.identity()));
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              entityManager.clear();
              Map<Long, UserEntity> storedUsers =
                  users.findAll().stream()
                      .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
              Map<String, Long> organizationIds = new HashMap<>();
              int checked = 0;
              for (ImportSourceEntity source : sources.findAll()) {
                if (source.getKind() == ImportSourceEntity.Kind.ORGANIZATION) {
                  organizationIds.put(source.getSourceKey(), source.getDepartment().getId());
                } else if (source.getKind() == ImportSourceEntity.Kind.EMPLOYEE) {
                  ImportPlan.Employee original = expected.get(source.getSourceKey());
                  UserEntity user = storedUsers.get(source.getUser().getId());
                  assertEquals(original.username().trim(), user.getUsername());
                  assertEquals(original.name().trim(), user.getName());
                  assertEquals(original.phone().trim(), user.getPhone());
                  assertEquals(original.position(), user.getPosition());
                  assertEquals(original.targetDepartment(), user.getDepartment().getName());
                  assertTrue(user.isEnabled());
                  assertTrue(user.getRoles().isEmpty());
                  assertEquals(original.row(), source.getSourceRow());
                  try {
                    assertEquals(
                        List.of(
                            original.name(),
                            original.username(),
                            original.company(),
                            original.department(),
                            original.position(),
                            original.phone()),
                        new ObjectMapper().readValue(source.getSourceJson(), List.class));
                  } catch (Exception exception) {
                    throw new AssertionError("T03来源六列不能读回", exception);
                  }
                  checked++;
                }
              }
              assertEquals(10000, checked);
              assertEquals(111, organizationIds.size());
              assertEquals(organizationIds.get("总公司"), organizationIds.get("公司领导"));
              UserEntity first = users.findByUsernameOrPhone("SG000001", "SG000001").getFirst();
              UserEntity second = users.findByUsernameOrPhone("SG000002", "SG000002").getFirst();
              UserEntity admin = users.findByUsernameOrPhone("admin", "admin").getFirst();
              assertTrue(
                  encoder.matches(CREDENTIALS.getEmployeePassword(), first.getPasswordHash()));
              assertTrue(encoder.matches(CREDENTIALS.getAdminPassword(), admin.getPasswordHash()));
              assertFalse(
                  encoder.matches(CREDENTIALS.getEmployeePassword(), admin.getPasswordHash()));
              assertNotEquals(first.getPasswordHash(), second.getPasswordHash());
              assertNull(admin.getPhone());
              assertTrue(admin.getRoles().isEmpty());
            });
  }
}
