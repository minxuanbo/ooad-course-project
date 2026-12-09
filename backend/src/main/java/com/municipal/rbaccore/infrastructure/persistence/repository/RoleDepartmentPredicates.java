package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.MapJoin;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Set;

/** 用关联表和可选的历史归属实现角色数据库分页的关系谓词。 */
public final class RoleDepartmentPredicates {
  private RoleDepartmentPredicates() {}

  /** 显式节点配置优先；传入的历史归属范围已按调用方的用例约束裁剪。 */
  public static Predicate allowed(
      Root<RoleEntity> role,
      CriteriaQuery<?> query,
      CriteriaBuilder builder,
      Long departmentId,
      Set<Long> legacyOwners) {
    if (departmentId == null) {
      return legacyOwner(role, builder, legacyOwners);
    }
    Subquery<Long> positive = query.subquery(Long.class);
    MapJoin<RoleEntity, Long, Boolean> grant = positive.correlate(role).joinMap("departmentRules");
    positive.select(grant.key()).where(
        builder.equal(grant.key(), departmentId), builder.isTrue(grant.value()));

    Subquery<Long> explicit = query.subquery(Long.class);
    MapJoin<RoleEntity, Long, Boolean> rule = explicit.correlate(role).joinMap("departmentRules");
    explicit.select(rule.key()).where(builder.equal(rule.key(), departmentId));
    return builder.or(
        builder.exists(positive),
        builder.and(builder.not(builder.exists(explicit)), legacyOwner(role, builder, legacyOwners)));
  }

  /** 部门只配置自定义角色，分别分页读取可用和未配置的共享定义。 */
  public static Predicate catalog(
      Root<RoleEntity> role, CriteriaQuery<?> query, CriteriaBuilder builder,
      Long departmentId, Set<Long> legacyOwners, boolean policyAllowed) {
    if (departmentId == null) return builder.conjunction();
    Predicate applicable = allowed(role, query, builder, departmentId, legacyOwners);
    return builder.and(
        custom(role, builder),
        policyAllowed ? applicable : builder.not(applicable));
  }

  /** 固定管理级别只属于系统内置，无级别角色均可由部门委派。 */
  public static Predicate custom(Root<RoleEntity> role, CriteriaBuilder builder) {
    return builder.isNull(role.get("managementLevel"));
  }

  /** 为可空旧外键返回确定布尔值，供已配置和未配置两种分页筛选使用。 */
  private static Predicate legacyOwner(
      Root<RoleEntity> role, CriteriaBuilder builder, Set<Long> legacyOwners) {
    return legacyOwners.isEmpty()
        ? builder.disjunction()
        : builder.and(
            builder.isNotNull(role.get("ownerDepartment").get("id")),
            role.get("ownerDepartment").get("id").in(legacyOwners));
  }
}
