package com.municipal.rbaccore.r14;

import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import org.junit.jupiter.api.Test;

/** 核对组织实体拒绝自指和循环的规则。 */
class R14DepartmentTreeEntityTest {
  /** 部门自指和循环在修改父级前拒绝，原树保持完整。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R14 部门自指和循环在修改父级前拒绝，原树保持完整。")
  void R14_DepartmentTreesRejectSelfAndCyclesBeforeChangingParent() {
    DepartmentEntity root = new DepartmentEntity("root", "根");
    DepartmentEntity child = new DepartmentEntity("child", "子");
    DepartmentEntity leaf = new DepartmentEntity("leaf", "叶");
    child.moveTo(root);
    leaf.moveTo(child);
    assertThrows(IllegalArgumentException.class, () -> root.moveTo(root));
    assertThrows(IllegalArgumentException.class, () -> root.moveTo(leaf));
    assertNull(root.getParent());
    assertSame(root, child.getParent());
    child.moveTo(null);
    root.moveTo(leaf);
    assertSame(leaf, root.getParent());
  }
}
