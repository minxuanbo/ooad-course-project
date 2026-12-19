package com.municipal.rbaccore.service.ddd.domain.model;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 人员账号与有效的管理级别，同级保护也能读取当前持有的停用角色。 */
public record User(
    Long id,
    String username,
    String passwordHash,
    String name,
    String phone,
    String position,
    Department department,
    boolean enabled,
    Set<Role> roles) {
  /** 将持久化账号身份与命令中的编号区分开。 */
  public record Key(Long value) {}

  /** 双入口使用同一检索文本，匹配结果可能为空或歧义。 */
  public record LoginIdentity(String value) {}

  /** 读取角色快照，避免从结果对象绕过整体替换。 */
  public User {
    roles = Set.copyOf(roles);
  }

  /** 只有启用的固定基础角色贡献级别。 */
  public int level() {
    return roles.stream()
        .filter(Role::enabled)
        .map(Role::managementLevel)
        .filter(java.util.Objects::nonNull)
        .mapToInt(Integer::intValue)
        .max()
        .orElse(Role.DEFAULT_LEVEL);
  }

  /** 部门维护需要达到固定的基层管理级别。 */
  public boolean managesDepartments() {
    return level() >= Role.FIRST_MANAGER_LEVEL;
  }

  /** 将整组角色作为一次聚合更新。 */
  User replaceRoles(Set<Role> selected) {
    return new User(
        id, username, passwordHash, name, phone, position, department, enabled, selected);
  }

  /** 停用账号，保留已授角色和来源信息。 */
  public User disable() {
    return new User(id, username, passwordHash, name, phone, position, department, false, roles);
  }

  /** 调动一次变更归属并保留两处都适用的角色，职位及账号状态保持原值。 */
  public User transfer(Department target, Set<Long> sourceAncestors, Set<Long> targetAncestors) {
    if (target.deleted()) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.DEPARTMENT_SCOPE_DENIED, "目标部门已删除");
    }
    Set<Role> retained =
        roles.stream()
            .filter(role -> role.applicable(department.id(), sourceAncestors))
            .filter(role -> role.applicable(target.id(), targetAncestors))
            .collect(Collectors.toUnmodifiableSet());
    return new User(id, username, passwordHash, name, phone, position, target, enabled, retained);
  }

  /** 保留身份、任职与角色，在验证通过后生成包含新哈希的不可变人员。 */
  public User withPasswordHash(String hash) {
    return new User(id, username, hash, name, phone, position, department, enabled, roles);
  }

  /** 当前手机号候选中不能有其他人员，成功后仅替换资料快照。 */
  public User withProfile(String name, String phone, String position, List<User> matches) {
    if (matches.stream().anyMatch(person -> !id.equals(person.id()))) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.LOGIN_IDENTITY_CONFLICT, "手机号已被其他账号占用");
    }
    return new User(id, username, passwordHash, name, phone, position, department, enabled, roles);
  }
}
