package com.municipal.rbaccore.service.ddd.application.user;

import com.municipal.rbaccore.service.ddd.application.support.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.ddd.domain.model.policy.RoleAssignmentPolicy;
import com.municipal.rbaccore.service.ddd.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.user.*;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 按筛选条件分页查询全组织人员，按管理范围和级别标记可写对象。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class DddUserQueryService implements UserQueryUseCase {
  private final AuthenticationUseCase authentication;
  private final UserRepository users;
  private final AuthorizationRepository authorization;
  private final ManagedApplications applications;
  private final ApplicationPermissionCatalog catalog;
  private final DddScope scope;
  private final DddDepartmentView departments;

  /** 人员筛选树显示全组织及真实父子关系。 */
  @Override
  public List<DepartmentResult> tree(String header) {
    User actor = actor(header);
    OrganizationFacts facts = scope.facts();
    return departments.build(actor, facts, facts.trustedRootId()).tree();
  }

  /** 相同数据库快照内计算条目和总数，目标保护使用同一主体。 */
  @Override
  public UserPageResult list(String header, UserQuery query) {
    User actor = actor(header);
    OrganizationFacts facts = scope.facts();
    OrganizationFacts.Scope visible = scope.directory(facts, query.getDepartmentId());
    OrganizationFacts.Scope selected =
        UserQuery.DIRECT.equals(query.getDepartmentScope())
            ? new OrganizationFacts.Scope(Set.of(query.getDepartmentId()))
            : visible;
    DomainPage<User> page =
        users.search(
            new SearchCriteria.Users(
                selected,
                query.getQ(),
                query.getEnabled(),
                query.getRoleId(),
                query.getPage(),
                query.getSize()));
    Long own = actor.department().id();
    boolean global = OrganizationPolicy.global(facts, own);
    OrganizationFacts.Scope writable = OrganizationPolicy.scope(facts, own);
    return new UserPageResult(
        page.items().stream()
            .map(
                user ->
                    DddResults.person(
                        user,
                        writable.departmentIds().contains(user.department().id())
                            && RoleAssignmentPolicy.canManage(actor, global, user)))
            .toList(),
        page.total(),
        page.page(),
        page.size());
  }

  /** 先校验实际详情读取权限，再从领域仓储读取员工授权事实。 */
  @Override
  public EffectivePermissionsResult effectivePermissions(String header, Long id) {
    authentication.require(header);
    AuthorizationFacts target =
        authorization
            .facts(new User.Key(id))
            .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "人员不存在"));
    boolean global = OrganizationPolicy.global(scope.facts(), target.user().department().id());
    return DddResults.permissionOverview(target, applications.codes(), catalog, global);
  }

  /** 最新有效身份只在本次查询中复用。 */
  private User actor(String header) {
    return users
        .find(new User.Key(authentication.require(header).id()))
        .orElseThrow(BusinessException::unauthorized);
  }
}
