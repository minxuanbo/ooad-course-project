package com.municipal.rbaccore.service.fullpower.application.department;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerScope;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerWrite;
import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.RoleRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.department.DepartmentRoleUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 编排可信根管理员的部门角色关系变更及既有分配保护。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FullPowerDepartmentRoleService implements DepartmentRoleUseCase {
  private final FullPowerWrite writes;
  private final FullPowerScope scope;
  private final UserRepository users;
  private final RoleRepository roles;

  /** 在人员授撤共用的锁内校验政策和当前持有人。 */
  @Override
  public void setAvailability(String header, Long departmentId, Long roleId, boolean allowed) {
    writes.scoped(
        header,
        identity -> {
          OrganizationFacts facts = scope.facts();
          User operator =
              users.find(new User.Key(identity.id())).orElseThrow(BusinessException::unauthorized);
          if (operator.level() != Role.ADMIN_LEVEL
              || !OrganizationPolicy.global(facts, operator.department().id())) {
            throw BusinessException.scopeDenied();
          }
          if (facts.departments().stream().noneMatch(node -> node.id().equals(departmentId))) {
            throw new BusinessException(404, "RESOURCE_NOT_FOUND", "部门不存在");
          }
          Role role =
              roles
                  .find(new Role.Key(roleId))
                  .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
          Set<Long> ancestors = OrganizationPolicy.ancestors(facts, departmentId);
          Role.DepartmentAvailability change =
              role.changeDepartmentAvailability(departmentId, ancestors, allowed);
          boolean assigned =
              change.changesApplicability()
                  && roles.assignedInDepartment(
                      new Department.Key(departmentId),
                      new Role.Selection(roles.hierarchy().dependantsOf(roleId)));
          roles.saveDepartmentRule(change.confirm(assigned));
          return null;
        });
  }
}
