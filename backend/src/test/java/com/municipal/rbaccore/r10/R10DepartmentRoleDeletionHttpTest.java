package com.municipal.rbaccore.r10;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对组织层级和部门维护规则。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R10DepartmentRoleDeletionHttpTest extends RoleManagementHttpFixture {
  private static final String DEPARTMENT_BY_ID = "/api/departments/%s";

  /** 旧角色历史归属仍阻止删除空节点。 */
  @Test
  @DisplayName("TC-R10 旧角色历史归属仍需有效且保护所属部门")
  void R10_DepartmentRoleValidationAndDeletion() throws Exception {
    String admin = token("t09-admin");
    long owner =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  DepartmentEntity node = new DepartmentEntity("t35-empty-owner", "空但有所属角色");
                  node.moveTo(departments.findById(rootId).orElseThrow());
                  return departments.save(node).getId();
                });
    legacyDepartmentRole("owned", "历史定义", owner);
    assertError(
        request("DELETE", DEPARTMENT_BY_ID.formatted(owner), admin, null), 409, "DEPARTMENT_NOT_EMPTY");
    assertFalse(departments.findById(owner).orElseThrow().isDeleted());
  }
}
