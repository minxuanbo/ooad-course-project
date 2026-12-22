package com.municipal.rbaccore.service.functional.department;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.department.DepartmentRoleUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleGraph;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 部门可用角色外壳在共同根锁内装载关联并执行变更。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalDepartmentRoleService implements DepartmentRoleUseCase {
  private final FunctionalGlobalManagementAccess access;
  private final FunctionalPersonnelAuthority authority;
  private final DepartmentJpaRepository departments;
  private final RoleJpaRepository roles;
  private final UserJpaRepository users;

  /** 变更节点关系之前校验管理员、目标有效性及已有分配。 */
  @Override
  public void setAvailability(String header, Long departmentId, Long roleId, boolean allowed) {
    access.writeAsActor(
        header,
        actor -> {
          if (!authority.snapshot(actor).administrator()) throw BusinessException.scopeDenied();
          departments
              .findById(departmentId)
              .filter(node -> !node.isDeleted())
              .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "部门不存在"));
          RoleEntity role =
              roles
                  .findById(roleId)
                  .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
          if (!role.isCustom()) {
            throw BusinessException.bad("INVALID_ARGUMENT", "系统内置角色不能设为部门可用");
          }
          Set<Long> ancestors = departments.ancestorIds(departmentId);
          boolean current =
              FunctionalEffectivePermissionService.departmentAvailable(role, departmentId, ancestors);
          if (current != allowed
              && (!allowed || role.getType() == RoleType.DEPARTMENT_CUSTOM)
              && users.hasVerifiedDepartmentRoleAssignment(
                  departmentId, FunctionalRoleGraph.dependantIds(roles, roleId))) {
            throw new BusinessException(
                409, "ROLE_AVAILABILITY_IN_USE", "请先撤回该部门员工依赖该角色的直接分配或继承关系");
          }
          Boolean explicit =
              allowed || FunctionalEffectivePermissionService.legacyApplies(role, ancestors)
                  ? allowed
                  : null;
          role.setDepartmentRule(departmentId, explicit);
          roles.save(role);
          return null;
        });
  }
}
