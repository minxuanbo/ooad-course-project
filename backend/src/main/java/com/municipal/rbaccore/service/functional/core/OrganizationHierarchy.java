package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.department.DepartmentType;
import java.util.Map;
import java.util.Set;

/** 可维护组织层级取决于父级类型和当前可信根资格。 */
public final class OrganizationHierarchy {
  private static final Map<DepartmentType, Set<DepartmentType>> CHILD_TYPES = Map.of(
      DepartmentType.HEADQUARTERS, Set.of(DepartmentType.COMPANY, DepartmentType.DEPARTMENT, DepartmentType.PROJECT),
      DepartmentType.COMPANY, Set.of(DepartmentType.DEPARTMENT, DepartmentType.PROJECT),
      DepartmentType.DEPARTMENT, Set.of(DepartmentType.PROJECT),
      DepartmentType.PROJECT, Set.of());

  private OrganizationHierarchy() {}

  /** 只有可信总部允许使用总部的下级规则。 */
  public static boolean allows(DepartmentType parent, DepartmentType child, boolean trustedRoot) {
    return (parent != DepartmentType.HEADQUARTERS || trustedRoot)
        && CHILD_TYPES.getOrDefault(parent, Set.of()).contains(child);
  }
}
