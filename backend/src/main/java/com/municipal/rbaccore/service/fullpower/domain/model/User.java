package com.municipal.rbaccore.service.fullpower.domain.model;

import com.municipal.rbaccore.service.fullpower.domain.collaboration.RoleCatalog;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.Getter;
import lombok.experimental.Accessors;

/** 人员实例持有身份、当前部门和直接角色，负责合法状态变更。 */
@Getter
@Accessors(fluent = true)
public final class User {
  private final Long id;
  private final String username;
  private String passwordHash;
  private String name;
  private String phone;
  private String position;
  private Department department;
  private boolean enabled;
  private Set<Role> roles;

  /** 将持久化账号身份与命令中的编号区分开。 */
  public record Key(Long value) {}

  /** 双入口使用同一检索文本，匹配结果可能为空或歧义。 */
  public record LoginIdentity(String value) {}

  /** 恢复人员快照，调用者不能从集合绕过角色维护。 */
  public User(
      Long id, String username, String passwordHash, String name, String phone, String position,
      Department department, boolean enabled, Set<Role> roles) {
    this.id = id;
    this.username = username;
    this.passwordHash = passwordHash;
    this.name = name;
    this.phone = phone;
    this.position = position;
    this.department = department;
    this.enabled = enabled;
    this.roles = Set.copyOf(roles);
  }

  /** 一次整组变更的意图，空预期值代表保留无快照的既有调用。 */
  public record RoleChange(List<Long> expected, List<Long> requested) {
    /** 保留请求规模以检查重复 ID。 */
    public RoleChange {
      expected = expected == null ? null : List.copyOf(expected);
      requested = List.copyOf(requested);
    }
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

  /** 有效五级是角色配置的必要条件，可信根与入口权限由外层准入提供。 */
  public boolean canAdministerRoles() {
    return enabled && level() == Role.ADMIN_LEVEL;
  }

  /** 只有可信根管理员允许管理同级和本人，局部操作者只能维护低级人员。 */
  public boolean canManage(User target, boolean global) {
    int currentLevel = level();
    return (global && currentLevel == Role.ADMIN_LEVEL)
        || (currentLevel >= Role.FIRST_MANAGER_LEVEL
            && !id.equals(target.id) && currentLevel > target.level());
  }

  /** 自身在完整授权决策通过后，原子地替换当前直接关系。 */
  public User changeRoles(RoleChange change, UserRoleAssignment delegation, RoleCatalog catalog) {
    delegation.requireEditable(this);
    Set<Long> existing = roles.stream().map(Role::id).collect(Collectors.toUnmodifiableSet());
    if (change.expected() != null && !existing.equals(Set.copyOf(change.expected()))) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.USER_ROLES_CHANGED, "角色已被其他操作修改，请重新读取后再保存");
    }

    Set<Long> requested = Set.copyOf(change.requested());
    Role.Selection selection = new Role.Selection(requested);
    Set<Role> selected = catalog.select(selection);
    Set<Long> resolved = selected.stream().map(Role::id).collect(Collectors.toUnmodifiableSet());
    if (resolved.size() != change.requested().size() || !resolved.equals(requested)) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_ROLE_SELECTION, "存在未知的角色ID");
    }
    RoleHierarchy sources = catalog.hierarchyFor(selection);
    boolean canAdd = selected.stream().filter(role -> !existing.contains(role.id()))
        .allMatch(role -> delegation.canAssign(role, sources));
    boolean canRevoke = roles.stream().filter(role -> !requested.contains(role.id()))
        .allMatch(delegation::canRemove);
    if (!canAdd || !canRevoke) {
      throw delegation.denied();
    }
    roles = Set.copyOf(selected);
    return this;
  }

  /** 停用账号，保留已授角色和来源信息。 */
  public User disable() {
    enabled = false;
    return this;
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
    department = target;
    roles = retained;
    return this;
  }

  /** 改密失败时指出哪项约束未满足，由应用层映射响应。 */
  public enum PasswordResult {
    INCORRECT,
    UNCHANGED,
    CHANGED
  }

  /** 使用当前哈希核实旧密码并拒绝复用，均通过后才生成新哈希。 */
  public PasswordResult changePassword(
      Predicate<String> matches, boolean samePassword, Supplier<String> encode) {
    if (!matches.test(passwordHash)) {
      return PasswordResult.INCORRECT;
    }
    if (samePassword) {
      return PasswordResult.UNCHANGED;
    }
    passwordHash = encode.get();
    return PasswordResult.CHANGED;
  }

  /** 人员自行取得新手机号的登录匹配事实，在确认无他人占用后一次更新资料。 */
  public void reviseProfile(
      String name, String phone, String position, Function<LoginIdentity, List<User>> lookup) {
    if (phone != null) {
      for (User match : lookup.apply(new LoginIdentity(phone))) {
        if (!id.equals(match.id())) {
          throw new DomainRuleViolation(
              DomainRuleViolation.Rule.LOGIN_IDENTITY_CONFLICT, "手机号已被其他账号占用");
        }
      }
    }
    this.name = name;
    this.phone = phone;
    this.position = position;
  }
}
