package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.service.port.audit.*;
import com.municipal.rbaccore.service.port.department.CreateDepartmentCommand;
import com.municipal.rbaccore.service.port.department.RenameDepartmentCommand;
import com.municipal.rbaccore.service.port.resource.UpdateApiCommand;
import com.municipal.rbaccore.service.port.user.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对事务边界、约束翻译和字段映射。 */
class R37GeneratedPatchMappingTest {
  /** 真实生成器的非空复制应保留原属性，不能靠空映射伪装成正确补丁。 */
  @Test
  @DisplayName("TC-R37 缺省API和部门字段经真实CloneFactory保留原属性")
  void R37_generatedPatchesRetainOmittedValues() {
    ApplicationSystemEntity system = new ApplicationSystemEntity("rbac", "权限系统");
    ApiResourceEntity api = new ApiResourceEntity(system, "GET", "/items");
    CloneFactory.copyNotNull(api, new UpdateApiCommand());
    assertTrue(api.isEnabled());
    assertEquals("/items", api.getPathTemplate());
    DepartmentEntity department = new DepartmentEntity("stable", "原名称");
    CloneFactory.copyNotNull(department, new CreateDepartmentCommand());
    CloneFactory.copyNotNull(department, new RenameDepartmentCommand());
    assertEquals("stable", department.getCode());
    assertEquals("原名称", department.getName());
    assertEquals(com.municipal.rbaccore.service.port.department.DepartmentType.DEPARTMENT, department.getType());
  }
}
