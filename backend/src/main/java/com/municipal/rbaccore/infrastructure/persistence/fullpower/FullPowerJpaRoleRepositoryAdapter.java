package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.repository.JpaWriteErrors;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleDepartmentPredicates;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.repository.RoleRepository;
import com.municipal.rbaccore.service.port.role.RoleType;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

/** 在数据库分页共享角色并存储完整直接权限关联。 */
@Repository
@RequiredArgsConstructor
public class FullPowerJpaRoleRepositoryAdapter implements RoleRepository {
  private final RoleJpaRepository rows;
  private final PermissionJpaRepository permissions;
  private final DepartmentJpaRepository departments;
  private final ApplicationSystemJpaRepository systems;
  private final UserJpaRepository users;

  /** 按编号加载完整角色，包含停用与外系统关联。 */
  @Override
  public Optional<Role> find(Role.Key key) {
    return rows.findById(key.value()).map(FullPowerJpaDomainMapper::role);
  }

  /** 父关系写入需要目标聚合的既有父边。 */
  @Override
  public Optional<Role> findForInheritance(Role.Key key) {
    return rows.findById(key.value()).map(FullPowerJpaDomainMapper::roleForInheritance);
  }

  /** 批量解析真实存在的选项，不替应用层忽略不存在的ID。 */
  @Override
  public Set<Role> select(Role.Selection selection) {
    return rows.findAllById(selection.ids()).stream()
        .map(FullPowerJpaDomainMapper::role)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 同一谓词提供当前页和总数。 */
  @Override
  public DomainPage<Role> search(SearchCriteria.Roles criteria) {
    String pattern = FullPowerJpaDomainQueries.pattern(criteria.q());
    Specification<RoleEntity> specification =
        (root, query, builder) ->
            builder.and(
                RoleDepartmentPredicates.catalog(
                    root,
                    query,
                    builder,
                    criteria.policyDepartmentId(),
                    criteria.policyAncestors(),
                    criteria.policyAllowed()),
                criteria.type() == null
                    ? builder.conjunction()
                    : builder.equal(root.get("type"), RoleType.valueOf(criteria.type().name())),
                criteria.ownerDepartmentId() == null
                    ? builder.conjunction()
                    : builder.equal(
                        root.get("ownerDepartment").get("id"), criteria.ownerDepartmentId()),
                builder.or(
                    builder.like(builder.lower(root.get("name")), pattern, '\\'),
                    builder.like(builder.lower(root.get("code")), pattern, '\\')),
                criteria.enabled() == null
                    ? builder.conjunction()
                    : builder.equal(root.get("enabled"), criteria.enabled()));
    return FullPowerJpaDomainQueries.read(
        rows,
        specification,
        criteria.page(),
        criteria.size(),
        page ->
            page.stream()
                .map(row -> FullPowerJpaDomainMapper.roleSummary(row, row.getDepartmentRules()))
                .toList());
  }

  /** 关系变更要保护节点内每一条持有记录。 */
  @Override
  public boolean assignedInDepartment(Department.Key department, Role.Selection selection) {
    return users.hasVerifiedDepartmentRoleAssignment(department.value(), selection.ids());
  }

  /** 一次读取直接连接后按领域角色身份建立图。 */
  @Override
  public RoleHierarchy hierarchy() {
    return FullPowerJpaDomainMapper.hierarchy(rows.inheritanceRoots());
  }

  /** 实际授予只读取当前选择所能到达的父权限。 */
  @Override
  public RoleHierarchy hierarchyFor(Role.Selection selection) {
    return FullPowerJpaDomainMapper.hierarchyFor(rows, selection.ids());
  }

  /** 根锁内同步已校验的关联，数据库错误沿现有保存边界转换。 */
  @Override
  public void saveParents(RoleHierarchy.ParentChange change) {
    JpaWriteErrors.persist(
        "角色继承",
        false,
        () -> {
          RoleEntity role = rows.findById(change.roleId()).orElseThrow();
          role.replaceParents(rows.findAllById(change.parentIds()));
          return rows.saveAndFlush(role);
        });
  }

  /** 在事务内更新集合的单一键，不重写角色的其他字段。 */
  @Override
  public void saveDepartmentRule(Role.DepartmentRule rule) {
    JpaWriteErrors.persist(
        "部门角色配置",
        false,
        () -> {
          RoleEntity role = rows.findById(rule.roleId()).orElseThrow();
          role.setDepartmentRule(rule.departmentId(), rule.allowed());
          return rows.save(role);
        });
  }

  /** 将聚合的完整直接授权同步到托管集合，约束错误在此边界翻译。 */
  @Override
  public Role save(Role value) {
    return JpaWriteErrors.persist(
        "角色",
        false,
        () -> {
          RoleEntity row =
              value.id() == null
                  ? new RoleEntity(value.code(), value.name())
                  : rows.findById(value.id()).orElseThrow();
          row.rename(value.name());
          row.setEnabled(value.enabled());
          if (value.type() == Role.Type.DEPARTMENT_CUSTOM)
            row.belongTo(
                value.ownerDepartment() == null
                    ? null
                    : departments.getReferenceById(value.ownerDepartment().id()));
          else if (value.type() == Role.Type.APPLICATION_PRESET)
            row.presetFor(systems.getReferenceById(value.application().id()));
          else row.setManagementLevel(value.managementLevel());
          Set<Long> ids =
              value.permissions().stream().map(Permission::id).collect(Collectors.toSet());
          row.replacePermissions(permissions.findAllById(ids));
          return FullPowerJpaDomainMapper.role(rows.saveAndFlush(row));
        });
  }

  /** 只查询目标角色的入向引用和父子边。 */
  @Override
  public Role.References references(Role role) {
    RoleJpaRepository.References row = rows.references(role.id());
    return new Role.References(row.getHolderCount(), row.getInheritanceCount(), row.getRuleCount());
  }

  /** 逐实体删除，以保留持久化监听器的授权签名校验。 */
  @Override
  public void delete(Role role) {
    JpaWriteErrors.persist("角色", false, () -> {
      rows.deleteById(role.id());
      rows.flush();
      return null;
    });
  }
}
