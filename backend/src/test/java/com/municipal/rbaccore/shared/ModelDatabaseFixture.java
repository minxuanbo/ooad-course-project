package com.municipal.rbaccore.shared;

import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ConstraintRelationQueries;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

/** 提供模型专库装配、独立持久化夹具和数据库约束断言。 */
@SpringBootTest(
    classes = ModelDatabaseFixture.ModelConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.config.name=application-core-model-test")
@Transactional
public abstract class ModelDatabaseFixture {
  /** 仅装配真实JPA和本机模型专库守卫，不启动产品HTTP或初始化用例。 */
  @Configuration(proxyBeanMethods = false)
  @EnableAutoConfiguration
  @EntityScan(basePackageClasses = DepartmentEntity.class)
  @Import({
    com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection.class,
    ConstraintRelationQueries.class
  })
  @EnableJpaRepositories(basePackageClasses = DepartmentJpaRepository.class)
  public static class ModelConfiguration {
    /** 在数据源创建前校验本机专库，禁止破坏性DDL连接业务库。 */
    @Bean
    static BeanFactoryPostProcessor databaseGuard(Environment environment) {

      requireIsolatedDatabase(environment.getRequiredProperty("spring.datasource.url"));
      return beanFactory -> {};
    }

    /** 仅允许本机明确的模型专库，防止create-drop落到其他库。 */
    public static void requireIsolatedDatabase(String url) {
      // create-drop 只能接专用测试库，校验先于 DataSource/EntityManagerFactory 实例化。
      Assert.isTrue(
          url.matches(
              "jdbc:mysql://(?:127\\.0\\.0\\.1|localhost):[0-9]{1,5}/rbac_core_t02_test(?:\\?.*)?"),
          "模型测试只允许本机独立 MySQL 库 rbac_core_t02_test");
    }
  }

  @Autowired
  protected DepartmentJpaRepository departments;

  @Autowired
  protected ApplicationSystemJpaRepository systems;

  @Autowired
  protected ApiResourceJpaRepository apis;

  @Autowired
  protected PermissionJpaRepository permissions;

  @Autowired
  protected RoleJpaRepository roles;

  @Autowired
  protected UserJpaRepository users;

  @Autowired
  protected ApplicationContext context;

  @Autowired
  protected DataSource dataSource;

  @Autowired
  protected PlatformTransactionManager transactionManager;

  @PersistenceContext
  protected EntityManager em;

  /** 关联同一测试场景的持久化夹具，便于重读后比较完整关系。 */
  protected record Sample(
      ApplicationSystemEntity system,
      DepartmentEntity root,
      DepartmentEntity child,
      PermissionEntity menu,
      PermissionEntity read,
      PermissionEntity other,
      ApiResourceEntity api,
      RoleEntity firstRole,
      RoleEntity secondRole,
      UserEntity user,
      UserEntity noRole) {}

  /** 构造多角色、无角色和共享API夹具，供持久化与约束场景复用。 */
  protected Sample sample() {
    ApplicationSystemEntity system =
        systems.saveAndFlush(new ApplicationSystemEntity("rbac-core", "模型样例"));
    DepartmentEntity root = departments.saveAndFlush(new DepartmentEntity("root", "根部门"));
    DepartmentEntity child = new DepartmentEntity("child", "子部门");
    child.moveTo(root);
    departments.saveAndFlush(child);
    ApiResourceEntity api =
        apis.saveAndFlush(new ApiResourceEntity(system, "GET", "/__t02__/people/{id}"));
    PermissionEntity menu =
        permissions.saveAndFlush(new PermissionEntity(system, "menu", "样例菜单", MENU));
    PermissionEntity read = new PermissionEntity(system, "read", "样例按钮", BUTTON);
    read.moveTo(menu);
    read.mapApi(api);
    permissions.saveAndFlush(read);
    PermissionEntity other = new PermissionEntity(system, "other", "另一个菜单", MENU);
    other.mapApi(api);
    permissions.saveAndFlush(other);
    RoleEntity firstRole = new RoleEntity("role-a", "角色甲");
    firstRole.grantPermission(menu);
    firstRole.grantPermission(read);
    roles.saveAndFlush(firstRole);
    RoleEntity secondRole = new RoleEntity("role-b", "角色乙");
    secondRole.grantPermission(other);
    roles.saveAndFlush(secondRole);
    roles.saveAndFlush(new RoleEntity("empty-role", "暂未授予权限"));
    UserEntity user = new UserEntity("user-1", "unchanged-hash", "样例人员", child, true);
    user.updateProfile("100000001", "样例岗位");
    user.assignRole(firstRole);
    user.assignRole(secondRole);
    users.saveAndFlush(user);
    UserEntity noRole =
        users.saveAndFlush(new UserEntity("user-2", "other-hash", "无角色人员", root, false));

    return new Sample(
        system, root, child, menu, read, other, api, firstRole, secondRole, user, noRole);
  }

  /** 读取当前隔离库的元数据或断言结果，不访问业务库。 */
  protected List<?> sqlList(String sql) {
    return em.createNativeQuery(sql).getResultList();
  }

  /** 在独立事务中触发数据库约束失败，核对SQL状态及回滚效果。 */
  protected void sqlError(int expectedCode, String sql) {
    PersistenceException exception =
        assertThrows(PersistenceException.class, () -> em.createNativeQuery(sql).executeUpdate());
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sqlException) {
        assertEquals(expectedCode, sqlException.getErrorCode());
        return;
      }
    }
    fail("Expected MySQL constraint error", exception);
  }
}
