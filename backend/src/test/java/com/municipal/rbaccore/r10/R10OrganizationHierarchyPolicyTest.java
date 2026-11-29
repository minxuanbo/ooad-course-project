package com.municipal.rbaccore.r10;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对组织层级和部门维护规则。 */
class R10OrganizationHierarchyPolicyTest extends AuthorizationFactsFixture {
  /** 组织类型允许矩阵逐项检查，不依靠Service绕过纯领域规则。 */
  @Test
  @DisplayName("TC-R10 组织层级允许矩阵及未知根、损坏循环全部有确定结果")
  void R10_checksHierarchyMatrixAndDamagedScopes() {
    Map<Department.Type, Set<Department.Type>> allowed = Map.of(
        Department.Type.HEADQUARTERS, Set.of(Department.Type.COMPANY, Department.Type.DEPARTMENT, Department.Type.PROJECT),
        Department.Type.COMPANY, Set.of(Department.Type.DEPARTMENT, Department.Type.PROJECT),
        Department.Type.DEPARTMENT, Set.of(Department.Type.PROJECT),
        Department.Type.PROJECT, Set.of());
    for (Department.Type parentType : Department.Type.values()) {
      Department parent = new Department(1L, "node", "组织", null, parentType, false);
      for (Department.Type childType : Department.Type.values()) {
        assertEquals(allowed.get(parentType).contains(childType),
            OrganizationPolicy.allowsChild(parent, childType, 1L), parentType + "/" + childType);
      }
    }
    assertFalse(OrganizationPolicy.allowsChild(root, Department.Type.COMPANY, 9L));
    OrganizationFacts empty = new OrganizationFacts(1L, List.of());
    assertTrue(OrganizationPolicy.scope(empty, 1L).departmentIds().isEmpty());
    assertFalse(OrganizationPolicy.global(empty, 1L));
    Department a = new Department(1L, "a", "甲", 2L, Department.Type.DEPARTMENT, false);
    Department b = new Department(2L, "b", "乙", 1L, Department.Type.DEPARTMENT, false);
    OrganizationFacts cycle = new OrganizationFacts(1L, List.of(a, b));
    assertEquals(Set.of(1L, 2L), OrganizationPolicy.scope(cycle, 1L).departmentIds());
    assertFalse(OrganizationPolicy.global(cycle, 1L));
    Department disconnected = new Department(3L, "orphan", "其他根", null, Department.Type.COMPANY, false);
    assertFalse(OrganizationPolicy.global(new OrganizationFacts(1L, List.of(root, disconnected)), 1L));
  }
}
