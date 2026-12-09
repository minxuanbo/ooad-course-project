package com.municipal.rbaccore.service.structured.department;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.department.DepartmentRoleUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.structured.role.StructuredRoleGraph;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 结构化部门可用角色维护直接操作关系，与人员写入共用根锁。 */
@Service
@RequiredArgsConstructor
@Transactional
public class StructuredDepartmentRoleService implements DepartmentRoleUseCase {
  private final StructuredGlobalManagementAccess access;
  private final StructuredPersonnelAuthority authority;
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
          if (!role.getType().custom()) {
            throw BusinessException.bad("INVALID_ARGUMENT", "该角色不支持配置部门可用范围");
          }
          Set<Long> ancestors = departments.ancestorIds(departmentId);
          boolean current =
              StructuredEffectivePermissionService.departmentAvailable(role, departmentId, ancestors);
          if (current != allowed
              && (!allowed || role.getType() == RoleType.DEPARTMENT_CUSTOM)
              && users.existsByDepartmentIdAndRolesIdIn(
                  departmentId, StructuredRoleGraph.dependantIds(roles, roleId))) {
            throw new BusinessException(
                409, "ROLE_AVAILABILITY_IN_USE", "请先撤回该部门员工依赖该角色的直接分配或继承关系");
          }
          Boolean explicit =
              allowed || StructuredEffectivePermissionService.legacyApplies(role, ancestors)
                  ? allowed
                  : null;
          role.setDepartmentRule(departmentId, explicit);
          roles.save(role);
          return null;
        });
  }
}
