package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Scope;
import com.municipal.rbaccore.service.port.security.RequestContext;
import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 从调用方事务投影实际配置关系，查询联结表时纳入已修改的托管集合。 */
@Repository
@RequiredArgsConstructor
public class ConstraintRelationQueries implements ConstraintMembershipGateway {
  private final EntityManager entityManager;
  private final PersonnelProtection protection;
  private final Optional<RequestContext> requests;

  /** 对当前页两类外键分别批量取名，不把同编号的角色和权限混用。 */
  @Override
  public Names names(List<Definition> rules) {
    return names(rules, new LinkedHashSet<>(), null);
  }

  /** 只在被授权处理人员授予的请求中提示员工姓名，其他写操作不披露人员资料。 */
  @Override
  public Names conflictNames(Definition rule, Long subject, Set<Long> sources) {
    Set<Long> roles = new LinkedHashSet<>(sources);
    String employee = null;
    if (rule.relation() == Relation.ROLE_PERMISSION) {
      roles.add(subject);
    } else {
      RequestContext.Operation operation = requests.map(RequestContext::operation).orElse(null);
      if (operation != null && ("/api/users/{id}/roles".equals(operation.template())
          || "/api/users".equals(operation.template()))) {
        employee = entityManager.find(UserEntity.class, subject).getName();
      }
    }
    return names(List.of(rule), roles, employee);
  }

  /** 名称只服务于提示和表单回显，权限按应用名区分。 */
  private Names names(List<Definition> rules, Set<Long> roles, String employee) {
    Set<Long> permissions = new LinkedHashSet<>();
    for (Definition rule : rules) {
      Set<Long> members = rule.relation() == Relation.USER_ROLE ? roles : permissions;
      members.addAll(rule.memberIds());
      members.addAll(rule.requiredIds());
      if (rule.relation() == Relation.ROLE_PERMISSION) {
        roles.addAll(rule.scopeIds());
      }
    }
    return new Names(
        names("select r.id, r.name from RoleEntity r where r.id in :ids", roles),
        names("select p.id, concat(p.system.name, ' · ', p.name) from PermissionEntity p"
            + " where p.id in :ids", permissions),
        employee);
  }

  /** 空集合无需访问数据库，查询语句始终由适配器定义。 */
  private Map<Long, String> names(String query, Set<Long> ids) {
    if (ids.isEmpty()) return Map.of();
    Map<Long, String> result = new LinkedHashMap<>();
    entityManager.createQuery(query, Object[].class).setParameter("ids", ids).getResultList()
        .forEach(row -> result.put((Long) row[0], (String) row[1]));
    return Map.copyOf(result);
  }

  /** 范围编号按主体类型分别查库，拒绝过期选择或已被删除的部门。 */
  @Override
  public void requireScopeTargets(Definition rule, String previousScope) {
    if (previousScope != null && !rule.scopeSpecified() && !Scope.ALL.name().equals(previousScope)) {
      throw BusinessException.bad("INVALID_ARGUMENT", "该规则限定了适用范围，请刷新后重新选择范围");
    }
    if (rule.scope() == Scope.ALL) {
      return;
    }
    String query = rule.scope() == Scope.DEPARTMENT
        ? "select count(d) from DepartmentEntity d where d.deleted=false and d.id in :ids"
        : rule.relation() == Relation.USER_ROLE
            ? "select count(u) from UserEntity u where u.id in :ids"
            : "select count(r) from RoleEntity r where r.id in :ids";
    long found = entityManager.createQuery(query, Long.class)
        .setParameter("ids", rule.scopeIds()).getSingleResult();
    if (found != rule.scopeIds().size()) {
      throw BusinessException.bad("INVALID_ARGUMENT", "适用范围包含不存在的对象，请刷新后重新选择");
    }
  }

  /** 调动和约束校验共享同一事务，按最新任职关系判断。 */
  @Override
  public Map<Long, Long> userDepartments() {
    return departmentLinks("select u.id, u.department.id from UserEntity u");
  }

  /** 只投影实际组织节点，根节点的上级以 0 表示。 */
  @Override
  public Map<Long, Long> departmentParents() {
    return departmentLinks("select d.id, coalesce(d.parent.id, 0L) from DepartmentEntity d"
        + " where d.deleted=false");
  }

  /** 分别投影人员任职与部门父子关系，不装载姓名或联系方式。 */
  private Map<Long, Long> departmentLinks(String query) {
    Map<Long, Long> result = new LinkedHashMap<>();
    for (Object[] row : entityManager.createQuery(query, Object[].class).getResultList()) {
      result.put((Long) row[0], (Long) row[1]);
    }
    return result;
  }

  /** 所有直接授予，包含停用人员及角色的保留关系。 */
  @Override
  public Map<Long, Set<Long>> userRoles() {
    return verifiedLinks(
        "select u.id, r.id, u.username, u.rolesSignature from UserEntity u left join u.roles r"
            + " order by u.id, r.id",
        UserEntity.ROLE_FACT);
  }

  /** 角色的直接权限集合。 */
  @Override
  public Map<Long, Set<Long>> rolePermissions() {
    return verifiedLinks(
        "select r.id, p.id, r.code, r.permissionsSignature from RoleEntity r left join r.permissions p"
            + " order by r.id, p.id",
        RoleEntity.PERMISSION_FACT);
  }

  /** RBAC1 配置图中的直接父关系。 */
  @Override
  public Map<Long, Set<Long>> roleParents() {
    // 内连接只返回已存在的父边，两个主键都非空。左连接的空成员另由 verifiedLinks 处理。
    List<Object[]> rows = entityManager.createQuery(
        "select r.id, p.id from RoleEntity r join r.parents p order by r.id, p.id", Object[].class)
        .getResultList();
    Map<Long, Set<Long>> result = new LinkedHashMap<>();
    for (Object[] row : rows) {
      result.computeIfAbsent((Long) row[0], ignored -> new LinkedHashSet<>()).add((Long) row[1]);
    }
    return result;
  }

  /** 核验投影视角的完整直接关系，左联结保留零成员和被删空的主体。 */
  private Map<Long, Set<Long>> verifiedLinks(String query, String purpose) {
    List<Object[]> rows = entityManager.createQuery(query, Object[].class).getResultList();
    Map<Long, Set<Long>> memberships = new LinkedHashMap<>();
    Map<Long, Object[]> owners = new LinkedHashMap<>();
    for (Object[] row : rows) {
      Long id = (Long) row[0];
      owners.putIfAbsent(id, row);
      Set<Long> members = memberships.computeIfAbsent(id, ignored -> new LinkedHashSet<>());
      if (row[1] instanceof Long member) members.add(member);
    }
    memberships.forEach((id, members) -> {
      Object[] owner = owners.get(id);
      protection.verifyMembership((String) owner[3], purpose, (String) owner[2], members);
    });
    return memberships;
  }
}
