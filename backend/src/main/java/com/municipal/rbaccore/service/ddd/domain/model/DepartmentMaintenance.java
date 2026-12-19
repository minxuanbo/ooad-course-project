package com.municipal.rbaccore.service.ddd.domain.model;

import com.municipal.rbaccore.service.ddd.domain.model.policy.OrganizationPolicy;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;

/** 用同一份组织事实决定人员可维护的节点，并生成合法的部门变更。 */
public final class DepartmentMaintenance {
  private final OrganizationFacts facts;
  private final Long own;
  private final boolean manager;
  private final boolean administrator;
  private final Set<Long> scope;

  /** 为一个操作者建立本次读或根锁后写的组织判断。 */
  public DepartmentMaintenance(User actor, OrganizationFacts facts) {
    this.facts = facts;
    own = actor.department().id();
    int level = actor.level();
    manager = actor.managesDepartments();
    administrator = level == Role.ADMIN_LEVEL && OrganizationPolicy.global(facts, own);
    scope = OrganizationPolicy.scope(facts, own).departmentIds();
  }

  /** 当前节点上至少可新增一种合法子节点才开放新增。 */
  public boolean canCreateBelow(Department parent) {
    return canManage(parent)
        && Arrays.stream(Department.Type.values())
            .anyMatch(type -> OrganizationPolicy.allowsChild(parent, type, facts.trustedRootId()));
  }

  /** 局部管理者可改严格下级，可信根管理员还可维护自己的节点。 */
  public boolean canEdit(Department node) {
    return canManage(node) && (!Objects.equals(node.id(), own) || administrator);
  }

  /** 删除同时受保护范围及当前人员、下级、角色占用限制。 */
  public boolean canDelete(Department node, OrganizationFacts.Usage usage) {
    return canEdit(node)
        && !Objects.equals(node.id(), facts.trustedRootId())
        && !usage.hasUsers()
        && !usage.hasChildren()
        && !usage.hasRoles();
  }

  /** 写入使用与查询按钮相同的节点保护。 */
  public void requireEdit(Department node) {
    if (!canEdit(node)) {
      throw denied();
    }
  }

  /** 查验组织范围、合法层级和同名冲突后才创建下级。 */
  public Department createChild(Department parent, String code, String name, Department.Type type) {
    if (!canManage(parent)) {
      throw denied();
    }
    if (!OrganizationPolicy.allowsChild(parent, type, facts.trustedRootId())) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_CHILD, "该层级不允许新增此类下级");
    }
    OrganizationPolicy.requireUnique(facts, parent.id(), name, null);
    return Department.child(code, name, parent.id(), type);
  }

  /** 改名使用同父节点的完整目录事实判重。 */
  public Department rename(Department node, String name) {
    requireEdit(node);
    OrganizationPolicy.requireUnique(facts, node.parentId(), name, node.id());
    return node.rename(name);
  }

  /** 只有可维护且不被占用的非根节点可以标记删除。 */
  public Department remove(Department node, OrganizationFacts.Usage usage) {
    OrganizationPolicy.requireNonRoot(node, facts);
    requireEdit(node);
    OrganizationPolicy.requireEmpty(usage);
    return node.tombstone();
  }

  /** 任职范围和管理级别同时成立。 */
  private boolean canManage(Department node) {
    return manager && scope.contains(node.id());
  }

  /** 只表达领域拒绝原因，应用层维持原有 HTTP 翻译。 */
  private DomainRuleViolation denied() {
    return new DomainRuleViolation(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED, "目标不在允许的管理范围内");
  }
}
