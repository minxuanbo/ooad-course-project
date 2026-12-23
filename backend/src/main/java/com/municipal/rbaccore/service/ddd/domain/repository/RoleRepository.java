package com.municipal.rbaccore.service.ddd.domain.repository;

import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.DomainPage;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.ddd.domain.model.SearchCriteria;
import java.util.Optional;
import java.util.Set;

/** 共享角色仓储保存定义与直接关联，不在此判断授予范围。 */
public interface RoleRepository {
  /** 按ID读取一个角色及完整直接权限。 */
  Optional<Role> find(Role.Key key);

  /** 解析所有存在的目标角色。 */
  Set<Role> select(Role.Selection selection);

  /** 列表仅装配当前页的角色摘要。 */
  DomainPage<Role> search(SearchCriteria.Roles criteria);

  /** 检查目标部门是否仍有持有人，包括停用员工。 */
  boolean assignedInDepartment(Department.Key department, Role.Selection selection);

  /** 读取当前全部显式父关系及相应角色事实。 */
  RoleHierarchy hierarchy();

  /** 只装配待授权角色可达的父权限事实。 */
  RoleHierarchy hierarchyFor(Role.Selection selection);

  /** 保存已由领域验证的完整直接父关系。 */
  void saveParents(RoleHierarchy.ParentChange change);

  /** 只变更目标节点对角色的配置关系。 */
  void saveDepartmentRule(Role.DepartmentRule rule);

  /** 保存角色的全部允许字段及直接权限。 */
  Role save(Role role);

  /** 包含持有人员、双向继承和约束的引用事实。 */
  Role.References references(Role role);

  /** 删除已核准且无引用的角色。 */
  void delete(Role role);
}
