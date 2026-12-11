package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleDepartmentPredicates;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.collaboration.AssignableRoleQueryGateway;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.port.role.RoleType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** 应用层提供委派上下文，查询网关在数据库中先筛选再分页。 */
@Component
@RequiredArgsConstructor
public class FullPowerJpaAssignableRoleQueryGateway implements AssignableRoleQueryGateway {
  private final RoleJpaRepository roles;

  /** 无论外系统权限是否停用，候选SQL都排除受污染角色。 */
  @Override
  public DomainPage<Role> candidates(Criteria criteria) {
    roles.verifyCandidatePermissions();
    String pattern = FullPowerJpaDomainQueries.pattern(criteria.q());
    Set<Long> legacyOwners = criteria.targetAncestorIds().stream()
        .filter(id -> criteria.customPermitted() || criteria.manageableOwnerIds().contains(id))
        .collect(Collectors.toUnmodifiableSet());
    Set<Long> unsafeHierarchy =
        FullPowerJpaDomainMapper.hierarchy(roles.inheritanceRoots())
            .excludedCandidates(criteria.allowedPermissionIds(), criteria.systemCodes());
    Specification<RoleEntity> filter =
        (root, query, builder) -> {
          Subquery<Long> excluded = query.subquery(Long.class);
          Join<RoleEntity, PermissionEntity> permission =
              excluded.correlate(root).join("permissions");
          Predicate outOfSubset =
              criteria.allowedPermissionIds().isEmpty()
                  ? builder.conjunction()
                  : builder.not(permission.get("id").in(criteria.allowedPermissionIds()));
          excluded
              .select(permission.get("id"))
              .where(
                  builder.or(
                      builder.not(permission.get("system").get("code").in(criteria.systemCodes())),
                      builder.and(
                          builder.isTrue(permission.get("enabled")),
                          builder.or(
                              builder.isTrue(permission.get("system").get("enabled")),
                              builder.notEqual(
                                  permission.get("system").get("code"),
                                  ApplicationSystem.CODE_RBAC)),
                          outOfSubset)));
          Predicate level = builder.le(root.get("managementLevel"), criteria.level());
          if (criteria.customPermitted()) {
            level = builder.or(level, builder.isNull(root.get("managementLevel")));
          }
          Predicate scopedRole = builder.equal(root.get("type"), RoleType.DEPARTMENT_CUSTOM);
          Predicate departmentAllowed =
              RoleDepartmentPredicates.allowed(
                  root, query, builder, criteria.targetDepartmentId(), legacyOwners);
          if (criteria.level() >= Role.FIRST_MANAGER_LEVEL) {
            level = builder.or(
                level, builder.and(RoleDepartmentPredicates.custom(root, builder), departmentAllowed));
          }
          Predicate applicable = builder.or(builder.not(scopedRole), departmentAllowed);
          return builder.and(
              builder.isTrue(root.get("enabled")),
              level,
              applicable,
              builder.not(builder.exists(excluded)),
              unsafeHierarchy.isEmpty()
                  ? builder.conjunction()
                  : builder.not(root.get("id").in(unsafeHierarchy)),
              builder.or(
                  builder.like(builder.lower(root.get("name")), pattern, '\\'),
                  builder.like(builder.lower(root.get("code")), pattern, '\\')));
        };
    return FullPowerJpaDomainQueries.read(
        roles,
        filter,
        criteria.page(),
        criteria.size(),
        page -> page.stream().map(FullPowerJpaDomainMapper::roleSummary).toList());
  }
}
