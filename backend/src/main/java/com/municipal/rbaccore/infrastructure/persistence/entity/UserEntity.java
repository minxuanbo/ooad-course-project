package com.municipal.rbaccore.infrastructure.persistence.entity;

import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelFieldConverter;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import jakarta.persistence.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.Assert;

/** RBAC 用户；username 即工号，手机号只是同一账号的另一登录入口。 */
@Entity
@EntityListeners(UserEntity.ProtectionListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
    name = "users",
    uniqueConstraints = {
      @UniqueConstraint(name = "uk_user_username", columnNames = "username"),
      @UniqueConstraint(name = "uk_user_phone", columnNames = "phone_lookup")
    })
@cn.edu.xmu.clonefactory.CopyTo({
  com.municipal.rbaccore.service.port.auth.IdentityResult.class,
  com.municipal.rbaccore.service.port.user.UserResult.class,
  com.municipal.rbaccore.service.port.user.UserWithRolesResult.class
})
public class UserEntity {
  public static final String ROLE_FACT = "user-roles";
  private static final String USER_FACT = "user-info";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(
      nullable = false,
      length = 100,
      columnDefinition = "varchar(100) COLLATE utf8mb4_0900_bin")
  private String username;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Convert(converter = PersonnelFieldConverter.Name.class)
  @Column(nullable = false, length = 512)
  private String name;

  @Convert(converter = PersonnelFieldConverter.Phone.class)
  @Column(length = 192)
  private String phone;

  @Getter(AccessLevel.NONE)
  @Column(name = "phone_lookup", columnDefinition = "char(64) COLLATE utf8mb4_0900_bin")
  private String phoneLookup;

  @Getter(AccessLevel.NONE)
  @Column(name = "info_signature", nullable = false, length = 81)
  private String infoSignature;

  @Getter(AccessLevel.NONE)
  @Column(name = "roles_signature", nullable = false, length = 81)
  private String rolesSignature;

  @Getter(AccessLevel.NONE)
  @Transient
  private PersonnelProtection protection;

  @Getter(AccessLevel.NONE)
  @Transient
  private boolean rolesVerified;

  /** 把人员事实验证绑定到加载，签名和业务写入共用实体所在事务。 */
  public static class ProtectionListener {
    private final PersonnelProtection protection;

    /** 按当前会话使用同一配置验证和生成索引。 */
    public ProtectionListener(PersonnelProtection protection) {
      this.protection = protection;
    }

    /** 验证已有人员资料，并保存关联校验所需的技术依赖。 */
    @PostLoad
    public void verify(UserEntity user) {
      protection.verify(user.infoSignature, USER_FACT, user.username, user.protectedFields());
      user.protection = protection;
    }

    /** 删除前验证当前人员的直接角色。 */
    @PreRemove
    public void verifyBeforeRemoval(UserEntity user) {
      user.verifyRoles();
    }

    /** 首次写入认证实际资料和最初直接角色集合，即便没有角色。 */
    @PrePersist
    public void initialize(UserEntity user) {
      user.protection = protection;
      synchronize(user);
      user.signRoles();
    }

    /** 在同一次行更新中刷新资料签名和精确登录索引。 */
    @PreUpdate
    public void synchronize(UserEntity user) {
      user.phoneLookup = protection.phoneIndex(user.phone);
      user.infoSignature = protection.sign(USER_FACT, user.username, user.protectedFields());
    }
  }

  @Column(length = 191)
  private String position;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "department_id",
      nullable = false,
      foreignKey =
          @ForeignKey(name = "fk_user_department")
  )
  private DepartmentEntity department;

  @Setter
  @Column(nullable = false)
  @cn.edu.xmu.clonefactory.CopyTo.Exclude({
    com.municipal.rbaccore.service.port.auth.IdentityResult.class,
    com.municipal.rbaccore.service.port.user.UserResult.class,
    com.municipal.rbaccore.service.port.user.UserWithRolesResult.class
  })
  private boolean enabled;

  @Getter(AccessLevel.NONE)
  @ManyToMany
  @JoinTable(
      name = "user_roles",
      joinColumns =
          @JoinColumn(
              name = "user_id",
              foreignKey =
                  @ForeignKey(name = "fk_user_role_user")
          ),
      inverseJoinColumns =
          @JoinColumn(
              name = "role_id",
              foreignKey =
                  @ForeignKey(name = "fk_user_role_role")
          )
  )
  @cn.edu.xmu.clonefactory.CopyTo.Exclude(com.municipal.rbaccore.service.port.user.UserResult.class)
  private Set<RoleEntity> roles = new LinkedHashSet<>();

  /** 创建账号时明确提供哈希、所属部门和状态，不生成另一份工号。 */
  public UserEntity(
      String username,
      String passwordHash,
      String name,
      DepartmentEntity department,
      boolean enabled) {
    Assert.hasText(username, "工号不能为空");
    Assert.isTrue(username.trim().length() <= 100, "工号不能超过100字符");
    Assert.hasText(name, "姓名不能为空");
    Assert.isTrue(name.trim().length() <= 100, "姓名不能超过100字符");
    Assert.notNull(department, "用户必须属于一个部门");
    this.username = username.trim();
    changePasswordHash(passwordHash);
    this.name = name.trim();
    this.department = department;
    this.enabled = enabled;
  }

  /** 改变人员归属；权限及范围校验由调用方的业务事务完成。 */
  public void moveTo(DepartmentEntity department) {
    Assert.notNull(department, "用户必须属于一个部门");
    this.department = department;
  }

  /** 只修改个人资料，手机号索引和资料签名由持久化回调一并刷新。 */
  public void reviseProfile(String name, String phone, String position) {
    Assert.hasText(name, "姓名不能为空");
    Assert.isTrue(name.length() <= 100, "姓名不能超过100字符");
    updateProfile(phone, position);
    this.name = name;
  }

  /** 保留手机号前导零，空白手机号不参与登录匹配与唯一性检查。 */
  public void updateProfile(String phone, String position) {
    String normalizedPhone = phone == null || phone.isBlank() ? null : phone.trim();
    Assert.isTrue(normalizedPhone == null || normalizedPhone.length() <= 32, "手机号不能超过32字符");
    Assert.isTrue(position == null || position.length() <= 191, "岗位不能超过191字符");
    this.phone = normalizedPhone;
    this.position = position;
  }

  /** 添加角色关联，不按岗位或角色名称推导权限。 */
  public void assignRole(RoleEntity role) {
    Assert.notNull(role, "角色不能为空");
    verifyRoles();
    if (roles.add(role) && protection != null) signRoles();
  }

  /** 解除角色关联，业务入口另行检查最后管理员保护。 */
  public void removeRole(RoleEntity role) {
    verifyRoles();
    if (roles.remove(role) && protection != null) signRoles();
  }

  /** 返回只读关联，避免绕过受控的角色变更入口。 */
  public Set<RoleEntity> getRoles() {
    verifyRoles();
    return Collections.unmodifiableSet(roles);
  }

  /** 验证首次读到的持久化集合，后续合法变更已经在当前事务中重签。 */
  private void verifyRoles() {
    if (protection == null || rolesVerified) return;
    protection.verifyMembership(rolesSignature, ROLE_FACT, username, roleIds());
    rolesVerified = true;
  }

  /** 把集合变化标记到所属行，集合与签名由同一事务提交或回滚。 */
  private void signRoles() {
    rolesSignature = protection.signMembership(ROLE_FACT, username, roleIds());
    rolesVerified = true;
  }

  /** 角色主键是直接授权关系的稳定成员标识。 */
  private List<Long> roleIds() {
    return roles.stream().map(RoleEntity::getId).toList();
  }

  /** 账号以唯一工号为主体，认证其登录资料和会影响准入的状态与归属。 */
  private List<String> protectedFields() {
    return Arrays.asList(passwordHash, name, phone, phoneLookup, position,
        department.getId().toString(), enabled ? "1" : "0");
  }

  /** 仅替换密码哈希，资料签名由原有的更新回调在同一事务刷新。 */
  public void changePasswordHash(String hash) {
    Assert.hasText(hash, "必须提供口令哈希");
    Assert.isTrue(hash.length() <= 100, "口令哈希不能超过100字符");
    this.passwordHash = hash;
  }
}
