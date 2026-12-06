package com.municipal.rbaccore.r09;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证人员调动作为一次领域行为处理归属和部门授权。 */
class R09PersonnelTransferAggregateTest {
  /** 只保留两处均适用的部门授权，不为转入部门自动增加角色。 */
  @Test
  @DisplayName("TC-R09 User 调动一次完成归属和角色清理")
  void R09_transfersWithOnlyApplicableRoles() {
    Department from = new Department(2L, "from", "调出", 1L, Department.Type.DEPARTMENT, false);
    Department to = new Department(3L, "to", "调入", 1L, Department.Type.DEPARTMENT, false);
    Role global = new Role(4L, "global", "全局角色", null, true, Set.of());
    Role both =
        new Role(
            5L,
            "both",
            "两处适用",
            null,
            true,
            Set.of(),
            Role.Type.DEPARTMENT_CUSTOM,
            null,
            null,
            Map.of(2L, true, 3L, true));
    Role sourceOnly =
        new Role(
            6L,
            "from-only",
            "仅调出部门",
            null,
            true,
            Set.of(),
            Role.Type.DEPARTMENT_CUSTOM,
            null,
            null,
            Map.of(2L, true));
    Role destinationOnly =
        new Role(
            7L,
            "to-only",
            "仅调入部门",
            null,
            true,
            Set.of(),
            Role.Type.DEPARTMENT_CUSTOM,
            null,
            null,
            Map.of(3L, true));
    Set<Role> original = Set.of(global, both, sourceOnly, destinationOnly);
    User employee = new User(8L, "employee", "hash", "员工", null, "岗位", from, true, original);

    User transferred = employee.transfer(to, Set.of(1L, 2L), Set.of(1L, 3L));

    assertEquals(to, transferred.department());
    assertEquals(Set.of(global, both), transferred.roles());
    assertEquals("岗位", transferred.position());
    assertEquals(original, employee.roles());
    Department deleted = new Department(3L, "to", "调入", 1L, Department.Type.DEPARTMENT, true);
    assertThrows(
        DomainRuleViolation.class,
        () -> employee.transfer(deleted, Set.of(1L, 2L), Set.of(1L, 3L)));
  }
}
