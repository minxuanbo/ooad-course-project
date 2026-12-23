package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.EmployeeBatch;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** R13 满血模型员工批次在登记前核实部门和登录标识。 */
class R13FullPowerEmployeeBatchTest {
  /** 已删除部门的行不参与登录标识查询，正确行也不能单独写入。 */
  @Test
  @DisplayName("TC-R13 满血模型批次拒绝已删除部门的申请，保留原行号且不生成口令")
  void R13_rejectsDeletedDepartmentBeforeEnrollment() {
    Department active = new Department(2L, "active", "工程部", 1L, Department.Type.DEPARTMENT, false);
    Department deleted = new Department(3L, "old", "旧部", 1L, Department.Type.DEPARTMENT, true);
    EmployeeBatch batch = new EmployeeBatch(List.of(
        new EmployeeBatch.Applicant(2, "001", "甲", active, null, null, null),
        new EmployeeBatch.Applicant(3, "002", "乙", deleted, "13000001235", null, null)), requested -> {
          assertEquals(Set.of(new User.LoginIdentity("001")), requested);
          return Set.of();
        });
    assertEquals(1, batch.problems().size());
    EmployeeBatch.Problem problem = batch.problems().getFirst();
    assertEquals(3, problem.row());
    assertTrue(problem.message().contains("部门"));
    assertThrows(IllegalStateException.class,
        () -> batch.enroll(() -> fail("错误批次不得生成口令")));
  }

  /** 同一批次成功登记一次后，不得再次创建员工。 */
  @Test
  @DisplayName("TC-R13 满血模型批次只允许登记一次，重复登记不再生成口令")
  void R13_preventsRepeatedEnrollment() {
    Department active = new Department(2L, "active", "工程部", 1L, Department.Type.DEPARTMENT, false);
    EmployeeBatch batch = new EmployeeBatch(List.of(
        new EmployeeBatch.Applicant(2, "001", "甲", active, null, null, null)), ids -> Set.of());
    List<User> users = batch.enroll(() -> "hashed");
    assertEquals(1, users.size());
    assertEquals("001", users.getFirst().username());
    assertEquals("hashed", users.getFirst().passwordHash());
    assertThrows(IllegalStateException.class,
        () -> batch.enroll(() -> fail("重复登记不得再生成口令")));
  }
}
