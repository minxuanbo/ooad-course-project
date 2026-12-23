package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.repository.JpaWriteErrors;
import com.municipal.rbaccore.infrastructure.persistence.entity.ImportSourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ImportSourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

/** 人员范围谓词在分页前应用；角色摘要以当前页批量加载。 */
@Repository
@RequiredArgsConstructor
public class FullPowerJpaUserRepositoryAdapter implements UserRepository {
  private final UserJpaRepository rows;
  private final RoleJpaRepository roles;
  private final DepartmentJpaRepository departments;
  private final ImportSourceJpaRepository sources;

  /** 读取账号及目标保护需要的角色摘要。 */
  @Override
  public Optional<User> find(User.Key key) {
    return rows.findById(key.value()).map(FullPowerJpaDomainMapper::person);
  }

  /** 保留双入口命中的全部人员，由领域策略决定歧义。 */
  @Override
  public List<User> match(User.LoginIdentity identity) {
    return rows.findByUsernameOrPhone(identity.value(), identity.value()).stream()
        .map(row -> FullPowerJpaDomainMapper.user(row, Set.of()))
        .toList();
  }

  /** 保存角色集合、归属及状态，同步约束和后续完整维护者查询。 */
  @Override
  public User save(User user) {
    return JpaWriteErrors.persist(
        "人员",
        false,
        () -> {
          UserEntity row = rows.findById(user.id()).orElseThrow();
          Set<Long> selected = user.roles().stream().map(Role::id).collect(Collectors.toSet());
          List.copyOf(row.getRoles()).stream()
              .filter(role -> !selected.contains(role.getId()))
              .forEach(row::removeRole);
          roles.findAllById(selected).forEach(row::assignRole);
          row.moveTo(departments.getReferenceById(user.department().id()));
          row.setEnabled(user.enabled());
          return FullPowerJpaDomainMapper.person(rows.saveAndFlush(row));
        });
  }

  /** 单建和批量导入使用相同人员映射。 */
  @Override
  public User create(User user) {
    return JpaWriteErrors.persist(
        "人员", false, () -> FullPowerJpaDomainMapper.person(rows.saveAndFlush(newEmployee(user))));
  }

  /** 服务端仅对候选标识做精确匹配，批次大小由导入入口限制。 */
  @Override
  public Set<User.LoginIdentity> occupied(Set<User.LoginIdentity> identifiers) {
    Set<String> values = identifiers.stream().map(User.LoginIdentity::value).collect(Collectors.toSet());
    return rows.occupiedIdentifiers(values).stream()
        .map(User.LoginIdentity::new).collect(Collectors.toUnmodifiableSet());
  }

  /** 在当前事务中一次写回整批人员，失败交由事务回滚。 */
  @Override
  public void createAll(List<User> employees) {
    JpaWriteErrors.persist("人员", false,
        () -> rows.saveAllAndFlush(employees.stream().map(this::newEmployee).toList()));
  }

  /** 新账号只写归属和个人资料，角色由独立的授权入口维护。 */
  private UserEntity newEmployee(User user) {
    UserEntity row = new UserEntity(user.username(), user.passwordHash(), user.name(),
        departments.getReferenceById(user.department().id()), user.enabled());
    row.updateProfile(user.phone(), user.position());
    return row;
  }

  /** 先按领域给定部门集合过滤，再应用搜索、状态和分页。 */
  @Override
  public DomainPage<User> search(SearchCriteria.Users criteria) {
    if (criteria.scope().departmentIds().isEmpty()) {
      return new DomainPage<>(criteria.page(), criteria.size(), 0, List.of());
    }
    Long adminId = adminUserId();
    Specification<UserEntity> specification =
        (root, query, builder) -> {
          List<Predicate> clauses = new ArrayList<>();
          clauses.add(root.get("department").get("id").in(criteria.scope().departmentIds()));
          if (criteria.enabled() != null)
            clauses.add(builder.equal(root.get("enabled"), criteria.enabled()));
          applyPersonnelOrder(query, builder, root, adminId);
          return builder.and(clauses.toArray(Predicate[]::new));
        };
    Page<UserEntity> page = rows.searchPersonnel(
        specification, criteria.q(), criteria.roleId(), PageRequest.of(criteria.page(), criteria.size()));
    List<User> items = page.isEmpty() ? List.of() : loadPageRoles(page.getContent());
    return new DomainPage<>(criteria.page(), criteria.size(), page.getTotalElements(), items);
  }

  /** 默认列表把独立初始化管理员放在数据库分页前首位，其余人员维持id稳定顺序。 */
  private void applyPersonnelOrder(
      jakarta.persistence.criteria.CriteriaQuery<?> query,
      jakarta.persistence.criteria.CriteriaBuilder builder,
      jakarta.persistence.criteria.Root<UserEntity> root,
      Long adminId) {
    // 计数查询的结果类型为Long，排序只用于内容查询，避免聚合查询携带无效ORDER BY。
    if (query.getResultType() == Long.class || query.getResultType() == long.class) return;
    if (adminId == null) {
      query.orderBy(builder.asc(root.get("id")));
      return;
    }
    query.orderBy(
        builder.asc(
            builder.selectCase()
                .when(builder.equal(root.get("id"), adminId), 0)
                .otherwise(1)),
        builder.asc(root.get("id")));
  }

  /** 独立初始化账号唯一，按来源类别定位，不按自定义工号猜测身份。 */
  private Long adminUserId() {
    return sources.findAllByKind(ImportSourceEntity.Kind.BOOTSTRAP).stream()
        .findFirst()
        .map(source -> source.getUser().getId())
        .orElse(null);
  }

  /** 批量读取同一页的角色，再依查询窗口原有顺序映射。 */
  private List<User> loadPageRoles(List<UserEntity> page) {
    Map<Long, UserEntity> indexed =
        rows.withRoles(page.stream().map(UserEntity::getId).toList()).stream()
            .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
    return page.stream().map(row -> FullPowerJpaDomainMapper.person(indexed.get(row.getId()))).toList();
  }

  /** 数据库按直接归属聚合人数，不读取人员明细。 */
  @Override
  public OrganizationFacts.Statistics statistics(OrganizationFacts.Scope scope) {
    if (scope.departmentIds().isEmpty()) return new OrganizationFacts.Statistics(0, 0, List.of());
    List<Long> ids = List.copyOf(scope.departmentIds());
    List<OrganizationFacts.Count> counts =
        rows.departmentCounts(ids).stream()
            .map(row -> new OrganizationFacts.Count((Long) row[0], (Long) row[1]))
            .toList();
    return new OrganizationFacts.Statistics(
        counts.stream().mapToLong(OrganizationFacts.Count::directUsers).sum(),
        rows.countByDepartmentIdInAndEnabledTrue(ids),
        counts);
  }

  /** 使用事务内受管实体的签名回调，不触碰人员的角色和组织。 */
  @Override
  public void savePassword(User user) {
    UserEntity row = rows.findById(user.id()).orElseThrow();
    row.changePasswordHash(user.passwordHash());
    rows.save(row);
  }

  /** 复用受管实体的加密、手机号索引和资料完整性保护。 */
  @Override
  public void saveProfile(User user) {
    UserEntity row = rows.findById(user.id()).orElseThrow();
    row.reviseProfile(user.name(), user.phone(), user.position());
    rows.saveAndFlush(row);
  }
}
