package com.municipal.rbaccore.service.structured.role;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.RoleHierarchyResult;
import com.municipal.rbaccore.service.port.role.RoleHierarchyUseCase;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 在事务脚本中检查角色继承并更新 JPA 托管集合。 */
@Service
@RequiredArgsConstructor
@Transactional
public class StructuredRoleHierarchyService implements RoleHierarchyUseCase {
  private final RoleJpaRepository roles;
  private final StructuredGlobalManagementAccess access;
  private final StructuredPersonnelAuthority authority;
  private final StructuredAuthenticationService authentication;
  private final StructuredEffectivePermissionService permissions;
  private final RequestContext requests;

  /** 写入前核对实际 API、可信根及有效五级，读取由共同入口切面授权。 */
  @Override
  public void checkTarget(String header, boolean write) {
    if (write) {
      requireAdministrator(access.require(header));
      return;
    }
    CurrentIdentity actor = authentication.require(header);
    RequestContext.Operation operation = requests.operation();
    if (operation == null) {
      throw BusinessException.unauthorized();
    }
    if (!permissions.allows(actor.id(), operation.method(), operation.template())) {
      throw BusinessException.forbidden();
    }
  }

  /** 读取完整配置关系，保留停用的父角色。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RoleHierarchyResult parents(String header, Long id) {
    checkTarget(header, false);
    return result(role(id));
  }

  /** 加根锁后校验每个父方向再原子替换，禁止并发形成环。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public RoleHierarchyResult replaceParents(String header, Long id, List<Long> ids) {
    try {
      return access.writeAsActor(
          header,
          actor -> {
            requireAdministrator(actor);
            RoleEntity child = role(id);
            List<RoleEntity> selected = roles.findAllById(Set.copyOf(ids));
            if (selected.size() != ids.size()) {
              throw new BusinessException(404, "RESOURCE_NOT_FOUND", "父角色不存在");
            }
            for (RoleEntity parent : selected) {
              if (StructuredRoleGraph.reachable(parent, ignored -> true).stream()
                  .anyMatch(node -> node.getId().equals(id))) {
                throw new BusinessException(409, "ROLE_INHERITANCE_CYCLE", "角色不能继承自身或形成循环");
              }
            }
            child.replaceParents(selected);
            return result(roles.saveAndFlush(child));
          });
    } catch (DataIntegrityViolationException | ConcurrencyFailureException failure) {
      throw new BusinessException(409, "DATA_CONFLICT", "角色继承保存冲突，请刷新后重试");
    } catch (DataAccessException failure) {
      throw new BusinessException(500, "INTERNAL_ERROR", "角色继承保存失败，请重试");
    }
  }

  /** 组织根资格由通用门禁核实，层级配置另外核对当前管理级别。 */
  private void requireAdministrator(CurrentIdentity actor) {
    if (authority.level(actor) != 5) {
      throw BusinessException.scopeDenied();
    }
  }

  /** 读取授权之后再报告未知角色。 */
  private RoleEntity role(Long id) {
    return roles
        .findById(id)
        .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
  }

  /** 投影保持固定 ID 顺序，配置关系独立于运行时启停。 */
  private RoleHierarchyResult result(RoleEntity child) {
    Comparator<RoleEntity> order = Comparator.comparing(RoleEntity::getId);
    return new RoleHierarchyResult(
        child.getId(),
        child.getParents().stream().sorted(order).map(this::parent).toList(),
        StructuredRoleGraph.reachable(child, ignored -> true).stream()
            .filter(role -> !role.getId().equals(child.getId()))
            .sorted(order)
            .map(this::parent)
            .toList());
  }

  /** 从角色定义读取固定展示字段。 */
  private RoleHierarchyResult.Parent parent(RoleEntity role) {
    return new RoleHierarchyResult.Parent(
        role.getId(), role.getCode(), role.getName(), role.isEnabled());
  }
}
