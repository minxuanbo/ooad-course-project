package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleDepartmentPredicates;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.port.role.RoleType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

/** 读取原始授权事实和执行已知条件的分页，实际授权仍由领域策略判定。 */
@Repository
@RequiredArgsConstructor
public class FullPowerJpaAuthorizationRepositoryAdapter implements AuthorizationRepository {
  private final UserJpaRepository users;
  private final RoleJpaRepository roles;
  private final DepartmentJpaRepository departments;

  /** 不调用结构化的有效权限查询，映射全部直接链。 */
  @Override
  public Optional<AuthorizationFacts> facts(User.Key key) {
    return users
        .findById(key.value())
        .map(row -> map(row, FullPowerJpaDomainMapper.hierarchyFor(roles, roleIds(row))));
  }

  /** 保存后限定到根直属有效人员，交给领域逐人核实独立覆盖。 */
  @Override
  public List<AuthorizationFacts> rootAccounts(Department.Key root) {
    List<UserEntity> accounts = users.findByDepartmentIdAndEnabledTrue(root.value());
    Set<Long> roots =
        accounts.stream()
            .flatMap(row -> roleIds(row).stream())
            .collect(Collectors.toUnmodifiableSet());
    RoleHierarchy graph = FullPowerJpaDomainMapper.hierarchyFor(roles, roots);
    return accounts.stream().map(row -> map(row, graph)).toList();
  }

  /** 无论外系统权限是否停用，候选SQL都排除受污染角色。 */
  @Override
  public DomainPage<Role> candidates(AuthorizationFacts.AssignableRoleCriteria criteria) {
    String pattern = FullPowerJpaDomainQueries.pattern(criteria.q());
    Set<Long> legacyOwners = criteria.targetAncestorIds().stream()
        .filter(id -> criteria.customPermitted() || criteria.manageableOwnerIds().contains(id))
        .collect(Collectors.toUnmodifiableSet());
    Set<Long> unsafeHierarchy =
        hierarchy().excludedCandidates(criteria.allowedPermissionIds(), criteria.systemCodes());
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

  /** 当前已授角色编号用于裁剪关联装配范围。 */
  private Set<Long> roleIds(UserEntity user) {
    return user.getRoles().stream().map(RoleEntity::getId).collect(Collectors.toUnmodifiableSet());
  }

  /** 权限事实沿同一事务当前继承图计算。 */
  private RoleHierarchy hierarchy() {
    return FullPowerJpaDomainMapper.hierarchy(roles.inheritanceRoots());
  }

  /** 将JPA集合快照映射为真正不可变的领域值。 */
  private AuthorizationFacts map(UserEntity row, RoleHierarchy graph) {
    return new AuthorizationFacts(
        FullPowerJpaDomainMapper.user(
            row,
            row.getRoles().stream()
                .map(FullPowerJpaDomainMapper::role)
                .collect(Collectors.toUnmodifiableSet())),
        departments.ancestorIds(row.getDepartment().getId()),
        graph);
  }
}
