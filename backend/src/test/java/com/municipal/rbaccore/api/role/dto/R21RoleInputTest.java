package com.municipal.rbaccore.api.role.dto;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.role.RoleType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 自定义角色及部门可用筛选的参数边界。 */
class R21RoleInputTest {
  /** 历史部门类型可识别而内置类型不可由用户创建。 */
  @Test
  @DisplayName("TC-R21 历史部门类型可识别而内置类型不可由用户创建")
  void R21_scope() throws Exception {
    RoleCreateDTO create = new RoleCreateDTO();
    create.setType(RoleType.DEPARTMENT_CUSTOM);
    assertTrue(create.isScopeValid());
    create.setType(RoleType.SYSTEM_BUILTIN);
    assertFalse(create.isScopeValid());
    RoleQueryDTO query = new RoleQueryDTO();
    query.setPolicyAllowed("false");
    assertFalse(query.isPolicyFilterValid());
    query.setAvailableToDepartmentId(1L);
    assertTrue(query.isPolicyFilterValid());
  }
}
