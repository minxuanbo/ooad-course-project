package com.municipal.rbaccore.r35;

import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.ModelDatabaseFixture;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.web.bind.annotation.RestController;

/** 在 Hibernate 模型专库核对映射表及约束；首次建库的授权版本表由 R40 核对。 */
class R35JpaSchemaContractTest extends ModelDatabaseFixture {
  /** 核对十八张映射表、核心十三外键及关联联合主键，拒绝旧模型混入。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R35 核对十八张映射表、核心十三外键及关联联合主键，拒绝旧模型混入。")
  void R35_MappedTablesAndConstraints() throws Exception {
    try (java.sql.Connection connection = dataSource.getConnection()) {
      assertEquals("MySQL", connection.getMetaData().getDatabaseProductName());
      assertTrue(connection.getMetaData().getDatabaseMajorVersion() >= 8);
      assertEquals("rbac_core_t02_test", connection.getCatalog());
    }
    assertEquals(
        List.of(
            "api_resources",
            "application_profiles",
            "bootstrap_receipts",
            "departments",
            "import_sources",
            "permission_apis",
            "permissions",
            "role_constraint_permissions",
            "role_constraint_roles",
            "role_constraint_scopes",
            "role_constraints",
            "role_department_rules",
            "role_inheritance",
            "role_permissions",
            "roles",
            "systems",
            "user_roles",
            "users"),
        sqlList(
            "SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() ORDER"
                + " BY table_name"));
    for (Map.Entry<String, List<String>> entry :
        Map.of(
                "user_roles",
                List.of("user_id", "role_id"),
                "role_permissions",
                List.of("role_id", "permission_id"),
                "permission_apis",
                List.of("permission_id", "api_id"),
                "role_department_rules",
                List.of("role_id", "department_id"),
                "role_inheritance",
                List.of("role_id", "parent_role_id"),
                "role_constraint_roles",
                List.of("constraint_id", "role_id"),
                "role_constraint_scopes",
                List.of("constraint_id", "subject_id"),
                "role_constraint_permissions",
                List.of("constraint_id", "permission_id"))
            .entrySet()) {
      assertEquals(
          new HashSet<>(entry.getValue()),
          new HashSet<>(
              sqlList(
                  "SELECT column_name FROM information_schema.key_column_usage WHERE"
                      + " table_schema=DATABASE() AND table_name='"
                      + entry.getKey()
                      + "' AND constraint_name='PRIMARY'")));
    }
    assertEquals(
        13,
        ((Number)
                em.createNativeQuery(
                        "SELECT count(*) FROM information_schema.table_constraints WHERE"
                            + " table_schema=DATABASE() AND constraint_type='FOREIGN KEY' AND"
                            + " table_name IN ('departments','systems','roles','users',"
                            + " 'permissions','api_resources','user_roles','role_permissions','permission_apis')")
                    .getSingleResult())
            .intValue());
    assertEquals(
        0,
        ((Number)
                em.createNativeQuery(
                        "SELECT count(*) FROM information_schema.triggers WHERE"
                            + " trigger_schema=DATABASE()")
                    .getSingleResult())
            .intValue());
    assertTrue(context.getBeansOfType(ApplicationRunner.class).isEmpty());
    assertTrue(context.getBeansWithAnnotation(RestController.class).isEmpty());
    assertFalse(context.containsBean("dataInitializer"));
    assertFalse(context.containsBean("databaseConstraints"));
    assertNull(context.getEnvironment().getProperty("rbac.session-hours"));
    assertEquals("never", context.getEnvironment().getProperty("spring.sql.init.mode"));
  }
}
