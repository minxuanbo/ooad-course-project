package com.municipal.rbaccore.r10;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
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
  /** 角色来源组合在API校验，所属角色也阻止软删除空部门。 */
  @Test
  @DisplayName("TC-R10 部门角色必须有效归属且阻止所属部门软删除")
  void R10_DepartmentRoleValidationAndDeletion() throws Exception {
    String admin = token("t09-admin");
    for (Map<String, Object> body :
        List.<Map<String, Object>>of(
            Map.of("code", "bad-scope", "name", "无所属", "type", "DEPARTMENT_CUSTOM"),
            Map.of("code", "bad-global", "name", "多余所属", "ownerDepartmentId", childId),
            Map.of("code", "bad-built", "name", "冒充内置", "type", "SYSTEM_BUILTIN"))) {
      assertError(request("POST", ROLES, admin, body), 400, "INVALID_ARGUMENT");
    }
    assertError(
        request(
            "POST",
            ROLES,
            admin,
            Map.of(
                "code",
                "unknown-owner",
                "name",
                "未知所属",
                "type",
                "DEPARTMENT_CUSTOM",
                "ownerDepartmentId",
                99999999)),
        404,
        "RESOURCE_NOT_FOUND");
    long owner =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  DepartmentEntity node = new DepartmentEntity("t35-empty-owner", "空但有所属角色");
                  node.moveTo(departments.findById(rootId).orElseThrow());
                  return departments.save(node).getId();
                });
    success(
        request(
            "POST",
            ROLES,
            admin,
            Map.of(
                "code",
                "owned",
                "name",
                "占用定义",
                "type",
                "DEPARTMENT_CUSTOM",
                "ownerDepartmentId",
                owner)),
        201);
    assertError(
        request("DELETE", "/api/departments/" + owner, admin, null), 409, "DEPARTMENT_NOT_EMPTY");
    assertFalse(departments.findById(owner).orElseThrow().isDeleted());
  }
}
