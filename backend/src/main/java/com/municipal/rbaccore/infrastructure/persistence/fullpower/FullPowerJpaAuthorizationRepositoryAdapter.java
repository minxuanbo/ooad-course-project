package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.repository.AuthorizationRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 恢复人员授权事实，运行授权由领域对象计算。 */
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

  /** 当前已授角色编号用于裁剪关联装配范围。 */
  private Set<Long> roleIds(UserEntity user) {
    return user.getRoles().stream().map(RoleEntity::getId).collect(Collectors.toUnmodifiableSet());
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
