package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 一次权限树变更所依赖的现行目录快照，校验节点所在的完整上下文。 */
public record PermissionTree(Map<Long, Permission> nodes) {
  /** 目录快照与仓储返回的可变映射隔离。 */
  public PermissionTree {
    nodes = Map.copyOf(nodes);
  }

  /** 父节点必须为同应用菜单，有子节点的权限不能改成叶子，且禁止形成环。 */
  void checkPlacement(Permission current, Long parentId, Permission.Type type) {
    if (type != Permission.Type.MENU
        && nodes.values().stream().anyMatch(node -> current.id().equals(node.parentId()))) {
      throw invalidTree();
    }
    if (parentId == null) {
      return;
    }
    Permission parent = nodes.get(parentId);
    if (parent == null
        || !parent.system().id().equals(current.system().id())
        || parent.type() != Permission.Type.MENU) {
      throw invalidTree();
    }
    Set<Long> visited = new HashSet<>();
    for (Permission node = parent; node != null; ) {
      if (current.id().equals(node.id()) || !visited.add(node.id())) {
        throw invalidTree();
      }
      node = node.parentId() == null ? null : nodes.get(node.parentId());
    }
  }

  /** 保留外部错误翻译所需的稳定领域规则。 */
  private DomainRuleViolation invalidTree() {
    return new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_TREE, "权限父级或类型违反树约束");
  }
}
