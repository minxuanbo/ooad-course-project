package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 校验非 HTTP 调用进入持久化层时也不能留下部分更新。 */
class R16PersonnelProfileBoundaryTest {
  /** 姓名校验和可选项校验任一失败时，全部字段都应保留原值。 */
  @Test
  @DisplayName("TC-R16 实体拒绝空白或过长姓名、超长电话和岗位，不产生局部变更")
  void R16_rejectsInvalidFieldsBeforeMutatingProfile() {
    UserEntity person =
        new UserEntity("U47", "encoded", "原姓名", new DepartmentEntity("dept", "部门"), true);
    person.reviseProfile("原姓名", "012345", "原岗位");
    assertThrows(IllegalArgumentException.class, () -> person.reviseProfile(" ", null, null));
    assertThrows(
        IllegalArgumentException.class, () -> person.reviseProfile("名".repeat(101), null, null));
    assertThrows(
        IllegalArgumentException.class, () -> person.reviseProfile("新姓名", "1".repeat(33), null));
    assertThrows(
        IllegalArgumentException.class, () -> person.reviseProfile("新姓名", null, "岗".repeat(192)));
    assertEquals("原姓名", person.getName());
    assertEquals("012345", person.getPhone());
    assertEquals("原岗位", person.getPosition());
  }
}
