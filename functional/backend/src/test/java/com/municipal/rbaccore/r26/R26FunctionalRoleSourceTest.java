package com.municipal.rbaccore.r26;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 任职配置和角色状态分别决定适用性与有效来源。 */
class R26FunctionalRoleSourceTest extends PermissionProjectionBoundaryFixture {
  /** 任职适用性与角色启用状态分别控制可见直接关系与可贡献的授权。 */
  @Test
  @DisplayName("TC-R26 删除历史归属后失去适用性，显式挂载也不能激活停用角色")
  void R26_distinguishesApplicabilityFromActivation() {
    DepartmentEntity legacy = new DepartmentEntity("OLD", "原部门");
    setField(legacy, "id", 9L);
    legacy.setDeleted(true);
    role.belongTo(legacy);
    when(departments.ancestorIds(3L)).thenReturn(Set.of(3L, 9L));
    assertThat(functional.applicableRoleIds(4L)).isEmpty();
    assertThat(functional.applicableRoleIds(99L)).isEmpty();
    role.setDepartmentRule(3L, true);
    role.setEnabled(false);
    assertThat(functional.applicableRoleIds(4L)).containsExactly(5L);
    assertThat(functional.activeRoleSources(user)).isEmpty();
    role.setEnabled(true);
    assertThat(functional.activeRoleSources(user)).containsOnlyKeys(role);
  }
}
