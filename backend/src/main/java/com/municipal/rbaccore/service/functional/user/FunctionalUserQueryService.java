package com.municipal.rbaccore.service.functional.user;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.entity.ImportSourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ImportSourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.user.DepartmentResult;
import com.municipal.rbaccore.service.port.user.UserPageResult;
import com.municipal.rbaccore.service.port.user.UserQuery;
import com.municipal.rbaccore.service.port.user.UserQueryUseCase;
import com.municipal.rbaccore.service.port.user.UserResult;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 读取全组织人员，按明确筛选分页并独立标记可写人员。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class FunctionalUserQueryService implements UserQueryUseCase {
  private final FunctionalAuthenticationService auth;
  private final FunctionalDepartmentScopeService scope;
  private final UserJpaRepository users;
  private final ImportSourceJpaRepository sources;
  private final FunctionalEffectivePermissionService permissions;
  private final com.municipal.rbaccore.service.functional.department.FunctionalDepartmentService
      organization;
  private final com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority
      authority;

  /** 截取用户选择的部门仅影响筛选，目录按真实父子关系返回。 */
  public List<DepartmentResult> tree(String header) {
    return organization.list(header);
  }

  /** 同一谓词用于条目和总数，能读取人员不意味着能修改。 */
  public UserPageResult list(String header, UserQuery query) {
    CurrentIdentity actor = auth.require(header);
    List<Long> departmentIds = scope.directoryIds(query.getDepartmentId());
    List<Long> selectedDepartments =
        UserQuery.DIRECT.equals(query.getDepartmentScope())
            ? List.of(query.getDepartmentId())
            : departmentIds;
    Long adminId = adminUserId();
    Specification<UserEntity> specification =
        (root, criteria, builder) -> {
          List<Predicate> predicates = new ArrayList<>();
          predicates.add(root.get("department").get("id").in(selectedDepartments));
          if (query.getRoleId() != null) {
            predicates.add(builder.equal(root.join("roles").get("id"), query.getRoleId()));
          }
          if (query.getEnabled() != null) {
            predicates.add(builder.equal(root.get("enabled"), query.getEnabled()));
          }
          applyPersonnelOrder(criteria, builder, root, adminId);
          return builder.and(predicates.toArray(Predicate[]::new));
        };
    Page<UserEntity> page = users.searchPersonnel(
        specification, query.getQ(), PageRequest.of(query.getPage(), query.getSize()));
    long total = page.getTotalElements();
    if (page.isEmpty()) {
      return new UserPageResult(List.of(), total, query.getPage(), query.getSize());
    }
    java.util.Map<Long, UserEntity> pageUsers =
        users.withRoles(page.getContent().stream().map(UserEntity::getId).toList()).stream()
            .collect(
                java.util.stream.Collectors.toMap(
                    UserEntity::getId, java.util.function.Function.identity()));
    com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority
            .AuthoritySnapshot
        actorAuthority = authority.snapshot(actor);
    Set<Long> writableDepartments = Set.copyOf(scope.allowedIds(actor));
    List<UserResult> items =
        page.getContent().stream()
            .map(
                user -> {
                  UserResult result = CloneFactory.copy(new UserResult(), user);
                  result.setEnabled(user.isEnabled());
                  result.setDepartmentId(user.getDepartment().getId());
                  result.setDepartmentName(user.getDepartment().getName());
                  UserEntity assigned = pageUsers.get(user.getId());
                  result.setWritable(
                      writableDepartments.contains(user.getDepartment().getId())
                          && authority.canManage(actorAuthority, assigned));
                  result.setRoles(
                      assigned.getRoles().stream()
                          .sorted(
                              Comparator.comparing(
                                  com.municipal.rbaccore.infrastructure.persistence.entity
                                          .RoleEntity
                                      ::getId))
                          .map(
                              role -> {
                                com.municipal.rbaccore.service.port.role.RoleResult summary =
                                    CloneFactory.copy(
                                        new com.municipal.rbaccore.service.port.role.RoleResult(),
                                        role);
                                summary.setEnabled(role.isEnabled());
                                return summary;
                              })
                          .toList());
                  return result;
                })
            .toList();
    return new UserPageResult(items, total, query.getPage(), query.getSize());
  }

  /** 先校验实际详情读取权限，再查询指定员工。 */
  @Override
  public EffectivePermissionsResult effectivePermissions(String header, Long id) {
    auth.require(header);
    UserEntity target =
        users
            .findById(id)
            .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "人员不存在"));
    CurrentIdentity subject =
        new CurrentIdentity(target.getId(), target.getUsername(), target.getDepartment().getId());
    return permissions.permissionOverview(target, scope.isGlobal(subject));
  }

  /** 默认列表把独立初始化管理员放在数据库分页前首位，其余人员维持id稳定顺序。 */
  private void applyPersonnelOrder(
      jakarta.persistence.criteria.CriteriaQuery<?> criteria,
      jakarta.persistence.criteria.CriteriaBuilder builder,
      jakarta.persistence.criteria.Root<UserEntity> root,
      Long adminId) {
    // 计数查询的结果类型为Long，排序只用于内容查询，避免聚合查询携带无效ORDER BY。
    if (criteria.getResultType() == Long.class || criteria.getResultType() == long.class) return;
    if (adminId == null) {
      criteria.orderBy(builder.asc(root.get("id")));
      return;
    }
    criteria.orderBy(
        builder.asc(
            builder.selectCase().when(builder.equal(root.get("id"), adminId), 0).otherwise(1)),
        builder.asc(root.get("id")));
  }

  /** 独立初始化账号唯一，按来源类别定位，不按自定义工号猜测身份。 */
  private Long adminUserId() {
    return sources.findAllByKind(ImportSourceEntity.Kind.BOOTSTRAP).stream()
        .findFirst()
        .map(source -> source.getUser().getId())
        .orElse(null);
  }
}
