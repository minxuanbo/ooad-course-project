package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.Optional;
import java.util.Set;

/** 变更任何托管节点前，先检查最终父级和类型。 */
public final class PermissionTree {
  private PermissionTree() {}

  /** 只需要父级所属应用与类型。 */
  public record Parent(Long system, PermissionType type) {}

  /** 先报告跨应用错误，再报告树形约束错误。 */
  public enum Problem {
    SYSTEM,
    TYPE
  }

  /** 跨应用父级优先拒绝。只在改成非菜单时才需要装载子节点。 */
  public static boolean needsChildren(Long system, PermissionType requested, Parent parent) {
    return requested != null && requested != PermissionType.MENU
        && (parent == null || system.equals(parent.system()));
  }

  /** 未指定类型表示保留当前类型。未挂父级时仍需保护已有子节点。 */
  public static Optional<Problem> validate(Long system, PermissionType requested,
                                           boolean hasChildren, Parent parent) {
    if (parent != null && !system.equals(parent.system())) return Optional.of(Problem.SYSTEM);
    if (hasChildren && needsChildren(system, requested, parent)) return Optional.of(Problem.TYPE);
    if (parent != null && parent.type() != PermissionType.MENU) return Optional.of(Problem.TYPE);
    return Optional.empty();
  }

  /** 父链既不能回到目标权限，也不能经过重复节点。 */
  public static boolean canVisit(Long target, Set<Long> ancestors, Long next) {
    return !target.equals(next) && !ancestors.contains(next);
  }
}
