package com.municipal.rbaccore.service.fullpower.application.role;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerRequestAccess;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerWrite;
import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.RoleRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.RoleHierarchyResult;
import com.municipal.rbaccore.service.port.role.RoleHierarchyUseCase;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 根锁后调用角色实例的继承行为，负责保存、回读及协议返回。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FullPowerRoleHierarchyService implements RoleHierarchyUseCase {
  private final RoleRepository roles;
  private final UserRepository users;
  private final OrganizationRepository organizations;
  private final FullPowerRequestAccess access;
  private final ManagementAccessUseCase global;
  private final FullPowerWrite writes;

  /** 入口校验写权限与可信根有效五级身份。 */
  @Override
  public void checkTarget(String header, boolean write) {
    if (write) {
      requireAdministrator(operator(global.require(header)));
    } else {
      access.require(header);
    }
  }

  /** 查询包含停用项的配置树，不把图中角色当成人员已授角色。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RoleHierarchyResult parents(String header, Long id) {
    access.require(header);
    return result(role(id), roles.hierarchy());
  }

  /** 根锁后重读图，先做环检查再写，并继续执行最后维护者保护。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public RoleHierarchyResult replaceParents(String header, Long id, List<Long> ids) {
    return writes.globalAsActor(
        header,
        actor -> {
          User operator = operator(actor);
          requireAdministrator(operator);
          Role child = roles.findForInheritance(new Role.Key(id))
              .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
          Department.Key root = organizations.trustedRoot().orElseThrow(BusinessException::scopeDenied);
          child.inheritFrom(operator, root, ids, roles);
          roles.saveParents(child.parentChange());
          return result(child, roles.hierarchy());
        });
  }

  /** 层级是全局授权配置，只有当前有效五级用户有写资格。 */
  private void requireAdministrator(User actor) {
    if (!actor.canAdministerRoles()) {
      throw BusinessException.scopeDenied();
    }
  }

  /** 将当前持久化人员事实提供给角色实例。 */
  private User operator(CurrentIdentity actor) {
    return users.find(new User.Key(actor.id())).orElseThrow(BusinessException::unauthorized);
  }

  /** 独立于角色列表分页找出目标，保留稳定的不存在错误。 */
  private Role role(Long id) {
    return roles
        .find(new Role.Key(id))
        .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
  }

  /** 按稳定角色 ID 返回直接与多层关系。 */
  private RoleHierarchyResult result(Role child, RoleHierarchy graph) {
    Comparator<Role> order = Comparator.comparing(Role::id);
    return new RoleHierarchyResult(
        child.id(),
        graph.parents(child.id()).sorted(order).map(this::parent).toList(),
        graph.ancestors(child).sorted(order).map(this::parent).toList());
  }

  /** 差异只在领域事实，协议不包含内部状态。 */
  private RoleHierarchyResult.Parent parent(Role role) {
    return new RoleHierarchyResult.Parent(role.id(), role.code(), role.name(), role.enabled());
  }
}
