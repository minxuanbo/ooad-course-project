package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Scope;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** RBAC2 只在配置关系上运行，规则处理器不接触数据库或启停后的视图。 */
public final class ConstraintRules {
  private ConstraintRules() {}

  /** 旧表单未表达范围意图时，只能替换原本就覆盖全部主体的规则。 */
  public static boolean acceptsReplacement(String previousScope, Definition next) {
    return Scope.ALL.name().equals(previousScope) || next.scopeSpecified();
  }

  /** 已按存储顺序装入的规则及其纯判定函数。 */
  public record Check(Definition definition, BiPredicate<Definition, Set<Long>> permits) {}

  /** 同一次写操作完成后的员工任职节点和未删除的部门父边。 */
  public record Departments(Map<Long, Long> assignments, Map<Long, Long> parents) {
    /** 只保留值快照，不能在判定期间回查可变的组织树。 */
    public Departments {
      assignments = Map.copyOf(assignments);
      parents = Map.copyOf(parents);
    }

    /** 直接选中的部门即使没有员工，也不允许被删除后静默缩小范围。 */
    public boolean targetsExist(List<Check> checks) {
      return checks.stream().map(Check::definition)
          .filter(rule -> rule.scope() == Scope.DEPARTMENT)
          .allMatch(rule -> parents.keySet().containsAll(rule.scopeIds()));
    }

    /** 每条规则只展开一次部门集合，按节点数限制父链遍历，防止异常环路。 */
    private Predicate<Long> employeesIn(Set<Long> roots) {
      Set<Long> covered = parents.keySet().stream()
          .filter(node -> Stream.iterate(node, parents::containsKey, parents::get)
              .limit(parents.size()).anyMatch(roots::contains))
          .collect(Collectors.toUnmodifiableSet());
      return employee -> covered.contains(assignments.getOrDefault(employee, 0L));
    }
  }

  /** 第一条不满足的规则和第一个受影响的主体。 */
  public record Violation(Definition rule, Long subject, Map<Long, Set<Long>> sources) {
    /** 事务回滚或调用者继续修改关系时，冲突解释仍保留当时的来源。 */
    public Violation {
      sources = sources.entrySet().stream().collect(Collectors.toUnmodifiableMap(
          Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
    }
  }

  /** 已通过定义校验的触发成员标记为普通端，共现所需成员标记为必需端。 */
  public static Map<Long, Boolean> members(Definition rule) {
    Map<Long, Boolean> members = new LinkedHashMap<>();
    rule.memberIds().forEach(id -> members.put(id, false));
    rule.requiredIds().forEach(id -> members.put(id, true));
    return Collections.unmodifiableMap(members);
  }

  /** 不接受上下限的规则要求这两个参数都省略。 */
  private static boolean noBounds(Definition rule) {
    return rule.minimum() == null && rule.maximum() == null;
  }

  /** 在读取成员关系之前验证基数上下限。 */
  public static boolean acceptsCardinality(Definition rule) {
    return rule.maximum() != null && rule.maximum() <= rule.memberIds().size()
        && rule.requiredIds().isEmpty();
  }

  /** 在读取成员关系之前验证互斥组参数。 */
  public static boolean acceptsMutex(Definition rule) {
    return rule.memberIds().size() >= 2 && rule.requiredIds().isEmpty() && noBounds(rule);
  }

  /** 在读取成员关系之前验证共现必需项。 */
  public static boolean acceptsCorequisite(Definition rule) {
    return !rule.requiredIds().isEmpty() && noBounds(rule);
  }

  /** 未持有组内任何成员始终合法，其余主体须满足上下界。 */
  public static boolean permitsCardinality(Definition rule, Set<Long> members) {
    long count = rule.memberIds().stream().filter(members::contains).count();
    int minimum = rule.minimum() == null ? 0 : rule.minimum();
    return count == 0 || (count >= minimum && count <= rule.maximum());
  }

  /** 配置成员包含最多一个互斥组元素。 */
  public static boolean permitsMutex(Definition rule, Set<Long> members) {
    return rule.memberIds().stream().filter(members::contains).limit(2).count() < 2;
  }

  /** 有任一触发成员才要求全部必需成员存在。 */
  public static boolean permitsCorequisite(Definition rule, Set<Long> members) {
    return rule.memberIds().stream().noneMatch(members::contains)
        || members.containsAll(rule.requiredIds());
  }

  /** 只为需要的关系构造闭包，保留规则顺序并按主体编号返回稳定失败。 */
  public static Optional<Violation> firstViolation(
      List<Check> rules,
      RoleInheritance graph,
      Map<Long, Set<Long>> userRoles,
      Map<Long, Set<Long>> rolePermissions,
      Departments departments) {
    Set<Relation> relations = rules.stream().map(check -> check.definition().relation())
        .collect(Collectors.toUnmodifiableSet());
    Map<Long, Set<Long>> roleClosures = Stream.concat(rolePermissions.keySet().stream(),
            userRoles.values().stream().flatMap(Set::stream)).distinct().collect(
        Collectors.toUnmodifiableMap(role -> role, role -> graph.configured(Set.of(role))));
    Map<Relation, Map<Long, Set<Long>>> memberships = relations.stream().collect(
        Collectors.toUnmodifiableMap(relation -> relation, relation -> switch (relation) {
          case USER_ROLE -> inheritedRoles(userRoles, roleClosures);
          case ROLE_PERMISSION -> inheritedPermissions(rolePermissions, roleClosures);
        }));
    return rules.stream().flatMap(check -> {
      Definition rule = check.definition();
      Predicate<Long> applies = applicableSubjects(rule, departments);
      return memberships.get(rule.relation()).entrySet().stream()
          .filter(subject -> applies.test(subject.getKey())).sorted(Map.Entry.comparingByKey())
          .filter(subject -> !check.permits().test(rule, subject.getValue()))
          .map(subject -> violation(rule, subject.getKey(), roleClosures, userRoles, rolePermissions));
    }).findFirst();
  }

  /** 范围只筛选本次判定的主体，不能裁剪参与继承的角色或权限。 */
  private static Predicate<Long> applicableSubjects(Definition rule, Departments departments) {
    Set<Long> selected = Set.copyOf(rule.scopeIds());
    return switch (rule.scope()) {
      case ALL -> subject -> true;
      case INCLUDE -> selected::contains;
      case EXCLUDE -> subject -> !selected.contains(subject);
      case DEPARTMENT -> departments.employeesIn(selected);
    };
  }

  /** 失败时只展开该主体的来源，保留同一成员经不同角色获得的完整解释。 */
  private static Violation violation(
      Definition rule, Long subject, Map<Long, Set<Long>> closure,
      Map<Long, Set<Long>> users, Map<Long, Set<Long>> permissions) {
    Map<Long, Set<Long>> sources = rule.relation() == Relation.USER_ROLE
        ? users.get(subject).stream().collect(Collectors.toUnmodifiableMap(role -> role, closure::get))
        : closure.get(subject).stream().collect(Collectors.toUnmodifiableMap(
            role -> role, role -> permissions.getOrDefault(role, Set.of())));
    return new Violation(rule, subject, sources);
  }

  /** 直接授予是种子，来源闭包合并后按编号去重。 */
  private static Map<Long, Set<Long>> inheritedRoles(
      Map<Long, Set<Long>> assignments, Map<Long, Set<Long>> closure) {
    return assignments.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
        user -> user.getValue().stream()
            .flatMap(role -> closure.get(role).stream())
            .collect(Collectors.toUnmodifiableSet())));
  }

  /** 对每个角色只比较配置的直接和父角色权限，不参考角色启停标记。 */
  private static Map<Long, Set<Long>> inheritedPermissions(
      Map<Long, Set<Long>> permissions, Map<Long, Set<Long>> closure) {
    return permissions.keySet().stream().collect(Collectors.toUnmodifiableMap(role -> role,
        role -> closure.get(role).stream()
            .flatMap(source -> permissions.getOrDefault(source, Set.of()).stream())
            .collect(Collectors.toUnmodifiableSet())));
  }
}
