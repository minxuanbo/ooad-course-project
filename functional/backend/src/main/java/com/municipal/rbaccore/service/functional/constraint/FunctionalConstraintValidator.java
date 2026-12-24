package com.municipal.rbaccore.service.functional.constraint;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleConstraintEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ConstraintRelationQueries;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleConstraintJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.error.ConstraintConflict;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Scope;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Type;
import com.municipal.rbaccore.service.functional.core.ConstraintRules;
import com.municipal.rbaccore.service.functional.core.RoleInheritance;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 在根锁后的授权写事务检查整个配置图，规则类型由已注册处理器决定。 */
@Component
public class FunctionalConstraintValidator {
  private final RoleConstraintJpaRepository rules;
  private final ConstraintRelationQueries queries;
  private final Map<String, FunctionalConstraintType> types;

  /** 注册重复编码时启动失败，避免运行期规则歧义。 */
  public FunctionalConstraintValidator(
      RoleConstraintJpaRepository rules, ConstraintRelationQueries queries,
      List<FunctionalConstraintType> handlers) {
    this.rules = rules;
    this.queries = queries;
    types = handlers.stream().collect(
        Collectors.toUnmodifiableMap(handler -> handler.type().code(), Function.identity()));
  }

  /** 给前端返回实际启用的表单类型。 */
  List<Type> types() {
    return types.values().stream().map(FunctionalConstraintType::type)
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
    List<ConstraintRules.Check> checks = current.stream().map(this::check).toList();
    boolean checkUsers = checks.stream()
        .anyMatch(check -> check.definition().relation() == Relation.USER_ROLE);
    boolean checkPermissions = checks.stream()
        .anyMatch(check -> check.definition().relation() == Relation.ROLE_PERMISSION);
    boolean checkDepartments = checks.stream()
        .anyMatch(check -> check.definition().scope() == Scope.DEPARTMENT);
    ConstraintRules.Departments departments = checkDepartments
        ? new ConstraintRules.Departments(queries.userDepartments(), queries.departmentParents())
        : new ConstraintRules.Departments(Map.of(), Map.of());
    if (!departments.targetsExist(checks)) {
      throw new BusinessException(409, "CONSTRAINT_SCOPE_IN_USE", "部门仍被授权约束引用，请先调整约束的适用范围");
    }
    RoleInheritance graph = new RoleInheritance(queries.roleParents());
    Map<Long, Set<Long>> userRoles = checkUsers ? queries.userRoles() : Map.of();
    Map<Long, Set<Long>> rolePermissions = checkPermissions ? queries.rolePermissions() : Map.of();
    ConstraintRules.firstViolation(checks, graph, userRoles, rolePermissions, departments)
        .ifPresent(this::reject);
  }

  /** 在读取边界绑定规则声明和当前注册的纯判定函数。 */
  private ConstraintRules.Check check(RoleConstraintEntity row) {
    Definition rule = definition(row);
    return new ConstraintRules.Check(rule, handler(rule.type()).decision());
  }

  /** 业务拒绝在事务中翻译为原有 HTTP 冲突。 */
  private void reject(ConstraintRules.Violation violation) {
    throw new ConstraintConflict(violation.rule(), violation.subject(), violation.sources(),
        queries.conflictNames(violation.rule(), violation.subject(), violation.sources().keySet()));
  }

  /** 未注册的类型不能被配置或跳过。 */
  private FunctionalConstraintType handler(String code) {
    FunctionalConstraintType type = types.get(code);
    if (type == null) {
      throw BusinessException.bad("INVALID_ARGUMENT", "约束类型未注册");
    }
    return type;
  }

  /** 将当前实体转换为纯规则函数使用的定义。 */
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
