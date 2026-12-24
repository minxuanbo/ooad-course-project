package com.municipal.rbaccore.service.structured.constraint;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleConstraintEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ConstraintRelationQueries;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleConstraintJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.error.ConstraintConflict;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Scope;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Type;
import com.municipal.rbaccore.service.structured.role.StructuredRoleGraph;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 在根锁后的授权写事务检查整个配置图，规则类型由已注册处理器决定。 */
@Component
public class StructuredConstraintValidator {
  private final RoleConstraintJpaRepository rules;
  private final ConstraintRelationQueries queries;
  private final Map<String, StructuredConstraintType> types;

  /** 注册重复编码时启动失败，避免运行期规则歧义。 */
  public StructuredConstraintValidator(
      RoleConstraintJpaRepository rules, ConstraintRelationQueries queries,
      List<StructuredConstraintType> handlers) {
    this.rules = rules;
    this.queries = queries;
    types = handlers.stream().collect(
        Collectors.toUnmodifiableMap(handler -> handler.type().code(), Function.identity()));
  }

  /** 给前端返回实际启用的表单类型。 */
  List<Type> types() {
    return types.values().stream().map(StructuredConstraintType::type)
        .sorted(Comparator.comparing(Type::code)).toList();
  }

  /** 拒绝未知类型或当前处理器不接受的输入。 */
  void validateDefinition(Definition rule) {
    if (!handler(rule.type()).accepts(rule)) {
      throw BusinessException.bad("INVALID_ARGUMENT", "规则成员和参数不符合该约束类型");
    }
  }

  /** 读取修改后的完整事实，冲突抛出业务异常使整个授权事务回滚。 */
  public void validateCurrent() {
    List<RoleConstraintEntity> current = rules.findAllByOrderByIdAsc();
    if (current.isEmpty()) {
      return;
    }
    boolean checkDepartments = current.stream()
        .anyMatch(row -> Scope.DEPARTMENT.name().equals(row.getScope()));
    Map<Long, Long> userDepartments = checkDepartments ? queries.userDepartments() : Map.of();
    Map<Long, Long> departmentParents = checkDepartments ? queries.departmentParents() : Map.of();
    Map<Long, Set<Long>> parents = queries.roleParents();
    Map<Long, Set<Long>> closures = new HashMap<>();
    Map<Relation, Map<Long, Set<Long>>> direct = new HashMap<>();
    Map<Relation, Map<Long, Set<Long>>> memberships = new HashMap<>();
    for (RoleConstraintEntity row : current) {
      Definition rule = definition(row);
      StructuredConstraintType type = handler(rule.type());
      Predicate<Long> applies = applicableSubjects(rule, userDepartments, departmentParents);
      Map<Long, Set<Long>> assigned = direct.computeIfAbsent(rule.relation(),
          relation -> relation == Relation.USER_ROLE ? queries.userRoles() : queries.rolePermissions());
      Map<Long, Set<Long>> subjects = memberships.computeIfAbsent(
          rule.relation(), relation -> readMemberships(relation, parents, closures, assigned));
      for (Map.Entry<Long, Set<Long>> subject : subjects.entrySet()) {
        if (!applies.test(subject.getKey())) {
          continue;
        }
        if (!type.permits(rule, subject.getValue())) {
          Long id = subject.getKey();
          Map<Long, Set<Long>> sources = new LinkedHashMap<>();
          if (rule.relation() == Relation.USER_ROLE) {
            assigned.get(id).forEach(role -> sources.put(role, closures.get(role)));
          } else {
            closures.get(id).forEach(role -> sources.put(role, assigned.getOrDefault(role, Set.of())));
          }
          throw new ConstraintConflict(rule, id, sources,
              queries.conflictNames(rule, id, sources.keySet()));
        }
      }
    }
  }

  /** 先确定被检查的员工或角色，不改变该主体所继承的角色和权限。 */
  private Predicate<Long> applicableSubjects(
      Definition rule, Map<Long, Long> userDepartments, Map<Long, Long> parents) {
    Set<Long> selected = new HashSet<>(rule.scopeIds());
    return switch (rule.scope()) {
      case ALL -> subject -> true;
      case INCLUDE -> selected::contains;
      case EXCLUDE -> subject -> !selected.contains(subject);
      case DEPARTMENT -> {
        if (!parents.keySet().containsAll(selected)) {
          throw new BusinessException(409, "CONSTRAINT_SCOPE_IN_USE", "部门仍被授权约束引用，请先调整约束的适用范围");
        }
        Set<Long> covered = subtree(selected, parents);
        yield employee -> covered.contains(userDepartments.get(employee));
      }
    };
  }

  /** 多个选中节点可能位于同一路径，每个下属部门只展开一次。 */
  private Set<Long> subtree(Set<Long> selected, Map<Long, Long> parents) {
    Map<Long, List<Long>> children = new HashMap<>();
    parents.forEach((child, parent) ->
        children.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(child));
    Set<Long> covered = new HashSet<>();
    ArrayDeque<Long> pending = new ArrayDeque<>(selected);
    while (!pending.isEmpty()) {
      Long node = pending.removeFirst();
      if (covered.add(node)) {
        pending.addAll(children.getOrDefault(node, List.of()));
      }
    }
    return covered;
  }

  /** 权限闭包以每个配置角色为主体，用户闭包只使用其直接授予种子。 */
  private Map<Long, Set<Long>> readMemberships(
      Relation relation, Map<Long, Set<Long>> parents, Map<Long, Set<Long>> closures,
      Map<Long, Set<Long>> assigned) {
    Map<Long, Set<Long>> result = new LinkedHashMap<>();
    Function<Long, Set<Long>> sources = id -> closures.computeIfAbsent(id,
        key -> StructuredRoleGraph.configuredIds(Set.of(key), parents));
    if (relation == Relation.USER_ROLE) {
      assigned.forEach((user, roles) -> {
        Set<Long> inherited = new HashSet<>();
        roles.forEach(role -> inherited.addAll(sources.apply(role)));
        result.put(user, inherited);
      });
    } else {
      for (Long role : assigned.keySet()) {
        Set<Long> inherited = new HashSet<>();
        sources.apply(role).forEach(source -> inherited.addAll(assigned.getOrDefault(source, Set.of())));
        result.put(role, inherited);
      }
    }
    return result;
  }

  /** 未注册的类型不能被配置或跳过。 */
  private StructuredConstraintType handler(String code) {
    StructuredConstraintType type = types.get(code);
    if (type == null) {
      throw BusinessException.bad("INVALID_ARGUMENT", "约束类型未注册");
    }
    return type;
  }

  /** 将当前实体转换为事务脚本使用的定义。 */
  static Definition definition(RoleConstraintEntity row) {
    Relation relation = Relation.valueOf(row.getRelation());
    Map<Long, Boolean> members =
        relation == Relation.USER_ROLE ? row.getRoleMembers() : row.getPermissionMembers();
    return new Definition(row.getName(), relation, row.getType(),
        ids(members, false), ids(members, true), row.getMinimum(), row.getMaximum(),
        Scope.valueOf(row.getScope()), row.getScopeIds().stream().sorted().toList());
  }

  /** 为可重复的回读按编号排序。 */
  private static List<Long> ids(Map<Long, Boolean> members, boolean required) {
    return members.entrySet().stream().filter(entry -> entry.getValue() == required)
        .map(Map.Entry::getKey).sorted().toList();
  }
}
