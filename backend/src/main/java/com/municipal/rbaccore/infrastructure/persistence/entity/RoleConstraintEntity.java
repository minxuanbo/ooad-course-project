package com.municipal.rbaccore.infrastructure.persistence.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Getter;

/** 授权约束及其稳定成员，成员外键分别指向角色与权限。 */
@Entity
@Table(name = "role_constraints")
@Getter
public class RoleConstraintEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(name = "relation_kind", nullable = false, length = 24)
  private String relation;

  @Column(name = "rule_type", nullable = false, length = 40)
  private String type;

  @Column(name = "lower_limit")
  private Integer minimum;

  @Column(name = "upper_limit")
  private Integer maximum;

  @org.hibernate.annotations.BatchSize(size = 100)
  @ElementCollection
  @CollectionTable(
      name = "role_constraint_roles",
      joinColumns =
          @JoinColumn(name = "constraint_id")
  )
  @MapKeyColumn(name = "role_id")
  @Column(name = "required_member", nullable = false)
  private Map<Long, Boolean> roleMembers = new LinkedHashMap<>();

  @org.hibernate.annotations.BatchSize(size = 100)
  @ElementCollection
  @CollectionTable(
      name = "role_constraint_permissions",
      joinColumns =
          @JoinColumn(name = "constraint_id")
  )
  @MapKeyColumn(name = "permission_id")
  @Column(name = "required_member", nullable = false)
  private Map<Long, Boolean> permissionMembers = new LinkedHashMap<>();

  /** 完整替换规则与成员，保留数据库编号。 */
  public void replace(
      String name, String relation, String type, Integer minimum, Integer maximum,
      Map<Long, Boolean> roles, Map<Long, Boolean> permissions) {
    this.name = name;
    this.relation = relation;
    this.type = type;
    this.minimum = minimum;
    this.maximum = maximum;
    roleMembers.keySet().retainAll(roles.keySet());
    roleMembers.putAll(roles);
    permissionMembers.keySet().retainAll(permissions.keySet());
    permissionMembers.putAll(permissions);
  }
}
