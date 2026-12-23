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

  /** 写入和页面共用本部门保护。范围与实际接口授权需要另外核实。 */
  public static boolean editable(Long target, Long own, int level, boolean global) {
    return level >= 2 && (!target.equals(own) || (level == 5 && global));
  }

  /** 当前节点可供选择的操作。 */
  public record Actions(boolean create, boolean edit, boolean delete) {}

  /** 同一次读取中的任职范围、路由授权和角色归属。 */
  public record Access(int level, boolean global, Long own, boolean create, boolean edit,
                       boolean delete, Long root, Set<Long> owners, Set<Long> writable) {
    /** 复制角色所属部门和可写部门集合，防止外部修改影响后续判断。 */
    public Access {
      owners = Set.copyOf(owners);
      writable = Set.copyOf(writable);
    }

    /** 只有受管的空叶子节点可以删除，且不能是根或历史角色的归属节点。 */
    public Actions actions(Long id, DepartmentType type, boolean empty) {
      boolean managed = level >= 2 && writable.contains(id);
      boolean mutable = managed && editable(id, own, level, global);
      boolean child = managed && type != DepartmentType.PROJECT
          && (type != DepartmentType.HEADQUARTERS || id.equals(root)) && create;
      boolean removable = mutable && !id.equals(root) && delete && !owners.contains(id) && empty;
      return new Actions(child, mutable && edit, removable);
    }
  }
}
