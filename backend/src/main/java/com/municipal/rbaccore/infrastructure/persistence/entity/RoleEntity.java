package com.municipal.rbaccore.infrastructure.persistence.entity;

import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.role.UpdateRoleCommand;
import jakarta.persistence.*;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.Assert;

/** 全局共享的角色定义，权限只通过显式关联授予，不按名称产生管理能力。 */
@Entity
@EntityListeners(RoleEntity.ProtectionListener.class)
@Table(
    name = "roles",
    uniqueConstraints =
        @UniqueConstraint(name = "uk_role_code", columnNames = "code")
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@cn.edu.xmu.clonefactory.CopyTo({RoleResult.class})
@cn.edu.xmu.clonefactory.CopyNotNullFrom(UpdateRoleCommand.class)
public class RoleEntity {
  public static final String PERMISSION_FACT = "role-permissions";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)

  private String code;

  @Column(nullable = false, length = 100)
  @lombok.Setter
  private String name;

  /** 固定基础角色管理级别；自定义角色为null，不能提高持有人级别。 */
  @Column(name = "management_level")
  private Integer managementLevel;

  @Enumerated(EnumType.STRING)
  @Column(name = "role_type", nullable = false, length = 24)
  private RoleType type = RoleType.GLOBAL_CUSTOM;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "owner_department_id",
      foreignKey =
          @ForeignKey(name = "fk_role_owner_department")
  )
  private DepartmentEntity ownerDepartment;

  /** 节点当前配置的角色资格，历史子树例外用显式拒绝表示。 */
  @ElementCollection
  @org.hibernate.annotations.BatchSize(size = 32)
  @CollectionTable(
      name = "role_department_rules",
      joinColumns =
          @JoinColumn(name = "role_id")
  )
  @MapKeyColumn(name = "department_id")
  @Column(name = "allowed", nullable = false)
  @Getter(AccessLevel.NONE)
  private Map<Long, Boolean> departmentRules = new LinkedHashMap<>();

  /** 只读配置，可在同一事务中解析新旧适用性。 */
  public Map<Long, Boolean> getDepartmentRules() {
    return Collections.unmodifiableMap(departmentRules);
  }

  /** 仅写当前部门的关系，空值移除持久化项。 */
  public void setDepartmentRule(Long departmentId, Boolean allowed) {
    if (allowed == null) departmentRules.remove(departmentId);
    else departmentRules.put(departmentId, allowed);
  }

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "application_id",
      foreignKey =
          @ForeignKey(name = "fk_role_application")
  )
  private ApplicationSystemEntity application;

  @Column(nullable = false)
  @Setter
  @cn.edu.xmu.clonefactory.CopyTo.Exclude({RoleResult.class})
  private boolean enabled = true;

  /** 同事务内批量装载角色权限，不保存跨请求授权快照。 */
  @org.hibernate.annotations.BatchSize(size = 32)
  @ManyToMany
  @JoinTable(
      name = "role_permissions",
      joinColumns =
          @JoinColumn(
              name = "role_id",
              foreignKey =
                  @ForeignKey(name = "fk_role_permission_role")
          ),
      inverseJoinColumns =
          @JoinColumn(
              name = "permission_id",
              foreignKey =
                  @ForeignKey(name = "fk_role_permission_permission")
          )
  )
  @Getter(AccessLevel.NONE)
  private Set<PermissionEntity> permissions = new LinkedHashSet<>();

  @Getter(AccessLevel.NONE)
  @Column(name = "permissions_signature", nullable = false, length = 81)
  private String permissionsSignature;

  @Getter(AccessLevel.NONE)
  @Transient
  private PersonnelProtection protection;

  @Getter(AccessLevel.NONE)
  @Transient
  private boolean permissionsVerified;

  /** 绑定持久化集合认证，签名与写入共用角色所在事务。 */
  public static class ProtectionListener {
    private final PersonnelProtection protection;

    /** 按当前应用配置核验或生成角色权限签名。 */
    public ProtectionListener(PersonnelProtection protection) {
      this.protection = protection;
    }

    /** 加载时保留懒集合，第一次使用它之前验证完整性。 */
    @PostLoad
    public void attach(RoleEntity role) {
      role.protection = protection;
    }

    /** 删除前验证当前角色的直接权限。 */
    @PreRemove
    public void verifyBeforeRemoval(RoleEntity role) {
      role.verifyPermissions();
    }

    /** 新建时认证完整的直接权限集合，包括零权限。 */
    @PrePersist
    public void initialize(RoleEntity role) {
      attach(role);
      role.signPermissions();
    }
  }

  /** 当前角色从这些父角色取得权限，关联自身角色的固定级别不变。 */
  @org.hibernate.annotations.BatchSize(size = 32)
  @ManyToMany
  @JoinTable(
      name = "role_inheritance",
      joinColumns =
          @JoinColumn(name = "role_id"),
      inverseJoinColumns =
          @JoinColumn(name = "parent_role_id")
  )
  @Getter(AccessLevel.NONE)
  private Set<RoleEntity> parents = new LinkedHashSet<>();

  /** 角色图的直接父关系只读。 */
  public Set<RoleEntity> getParents() {
    return Collections.unmodifiableSet(parents);
  }

  /** 在加锁校验后同步直接父关系，保留 JPA 托管集合。 */
  public void replaceParents(Collection<RoleEntity> selected) {
    List<RoleEntity> desired = List.copyOf(selected);
    parents.clear();
    parents.addAll(desired);
  }

  /** 创建必要定义，编码在创建后不再提供修改入口。 */
  public RoleEntity(String code, String name) {
    Assert.hasText(code, "角色编码不能为空");
    Assert.hasText(name, "角色名称不能为空");
    this.code = code.trim();
    this.name = name.trim();
  }

  /** 更名不改变权限、编码或人员管理范围。 */
  public void rename(String name) {
    Assert.hasText(name, "角色名称不能为空");
    this.name = name.trim();
  }

  /** 无固定级别的角色统一可以配置部门委派。 */
  public boolean isCustom() {
    return managementLevel == null;
  }

  /** 固定级别角色由初始化显式设置；自定义及应用角色不能附带管理级别。 */
  public void setManagementLevel(Integer level) {
    this.managementLevel = level;
    this.type = level == null ? RoleType.GLOBAL_CUSTOM : RoleType.SYSTEM_BUILTIN;
    this.ownerDepartment = null;
    this.application = null;
  }

  /** 声明角色由部门配置授予资格，兼容既有客户端提供的历史归属。 */
  public void belongTo(DepartmentEntity department) {
    this.type = RoleType.DEPARTMENT_CUSTOM;
    this.ownerDepartment = department;
    this.application = null;
    this.managementLevel = null;
  }

  /** 通用应用预置来源来自显式接入配置，不把业务身份加入RBAC内置判断。 */
  public void presetFor(ApplicationSystemEntity system) {
    Assert.notNull(system, "应用预置角色必须指定来源应用");
    this.type = RoleType.APPLICATION_PRESET;
    this.application = system;
    this.ownerDepartment = null;
    this.managementLevel = null;
  }

  /** 授予一个显式权限，菜单父子关系不隐含其他授权。 */
  public void grantPermission(PermissionEntity permission) {
    Assert.notNull(permission, "权限不能为空");
    verifyPermissions();
    if (permissions.add(permission) && protection != null) signPermissions();
  }

  /** 移除直接授权，不删除权限定义和其他角色的引用。 */
  public void revokePermission(PermissionEntity permission) {
    verifyPermissions();
    if (permissions.remove(permission) && protection != null) signPermissions();
  }

  /** 在当前事务内整体替换直接权限，保留 Hibernate 管理的集合实例。 */
  public void replacePermissions(Collection<PermissionEntity> selected) {
    List<PermissionEntity> desired = List.copyOf(selected);
    verifyPermissions();
    permissions.clear();
    permissions.addAll(desired);
    if (protection != null) signPermissions();
  }

  /** 集合只读，修改必须经过Service及持久化数据约束入口和调用方事务。 */
  public Set<PermissionEntity> getPermissions() {
    verifyPermissions();
    return Collections.unmodifiableSet(permissions);
  }

  /** 验证首次读取的持久化集合，后续合法变更已在本事务重签。 */
  private void verifyPermissions() {
    if (protection == null || permissionsVerified) return;
    protection.verifyMembership(permissionsSignature, PERMISSION_FACT, code, permissionIds());
    permissionsVerified = true;
  }

  /** 保留集合和签名的同事务提交，即使只更改关联表。 */
  private void signPermissions() {
    permissionsSignature = protection.signMembership(PERMISSION_FACT, code, permissionIds());
    permissionsVerified = true;
  }

  /** 权限主键是直接授权关系的稳定成员标识。 */
  private List<Long> permissionIds() {
    return permissions.stream().map(PermissionEntity::getId).toList();
  }
}
