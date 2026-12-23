package com.municipal.rbaccore.r12;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.OrganizationHierarchy;
import com.municipal.rbaccore.service.functional.core.OrganizationHierarchy.Access;
import com.municipal.rbaccore.service.functional.core.OrganizationHierarchy.Actions;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证节点可写范围、本人任职节点、项目叶子和角色归属共同限制操作。 */
class R12FunctionalNodeActionsTest {

  /** 节点可写范围、本人任职节点、项目叶子和角色归属共同限制操作。 */
  @Test
  @DisplayName("TC-R12 节点可写范围、本人任职节点、项目叶子和角色归属共同限制操作")
  void R12_NodeActions() {
    assertThat(OrganizationHierarchy.editable(2L, 1L, 1, false)).isFalse();
    assertThat(OrganizationHierarchy.editable(1L, 1L, 5, false)).isFalse();
    Access manager = new Access(3, false, 2L, true, true, true, 1L,
        Set.of(3L), Set.of(2L, 3L, 4L));
    assertThat(manager.actions(2L, DepartmentType.COMPANY, true)).isEqualTo(new Actions(true, false, false));
    assertThat(manager.actions(3L, DepartmentType.PROJECT, true)).isEqualTo(new Actions(false, true, false));
    assertThat(manager.actions(4L, DepartmentType.DEPARTMENT, false)).isEqualTo(new Actions(true, true, false));
    assertThat(manager.actions(4L, DepartmentType.DEPARTMENT, true)).isEqualTo(new Actions(true, true, true));
    assertThat(manager.actions(1L, DepartmentType.HEADQUARTERS, true)).isEqualTo(new Actions(false, false, false));
    Access admin = new Access(5, true, 1L, true, true, true, 1L, Set.of(), Set.of(1L, 2L));
    assertThat(admin.actions(1L, DepartmentType.HEADQUARTERS, true)).isEqualTo(new Actions(true, true, false));
    assertThat(admin.actions(2L, DepartmentType.HEADQUARTERS, true)).isEqualTo(new Actions(false, true, true));
  }
}
