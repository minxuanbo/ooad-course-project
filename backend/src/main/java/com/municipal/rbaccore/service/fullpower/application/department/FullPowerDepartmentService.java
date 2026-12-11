package com.municipal.rbaccore.service.fullpower.application.department;

import com.municipal.rbaccore.service.fullpower.application.support.*;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.user.DepartmentResult;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 部门范围查询、新增合法下级、改名及空节点墓碑。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FullPowerDepartmentService implements DepartmentUseCase {
  private final AuthenticationUseCase authentication;
  private final FullPowerRequestAccess access;
  private final FullPowerWrite writes;
  private final FullPowerScope scope;
  private final FullPowerDepartmentView view;
  private final OrganizationRepository departments;
  private final UserRepository users;

  /** 解析请求前核实实际操作权限和部门目标。 */
  @Override
  public void checkTarget(String header, Long id, boolean write) {
    User actor = person(access.require(header));
    if (write && !actor.managesDepartments()) throw BusinessException.scopeDenied();
    if (id != null) {
      OrganizationFacts facts = scope.facts();
      Department node = target(actor, facts, id);
      if (write && !new DepartmentMaintenance(actor, facts).canEdit(node)) {
        throw BusinessException.scopeDenied();
      }
    }
  }

  /** 读取全组织的真实树，写操作标记继续按目标范围计算。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public List<DepartmentResult> list(String header) {
    User actor = person(authentication.require(header));
    OrganizationFacts facts = scope.facts();
    return view.build(actor, facts, facts.trustedRootId()).tree();
  }

  /** 祖先范围和合法父子类型在拿到根锁后再判断。 */
  @Override
  public DepartmentResult create(String header, CreateDepartmentCommand command) {
    return writes.scoped(
        header,
        identity -> {
          User actor = person(identity);
          OrganizationFacts facts = scope.facts();
          Department parent = target(actor, facts, command.getParentId());
          DepartmentMaintenance maintenance = new DepartmentMaintenance(actor, facts);
          Department.Type child = Department.Type.valueOf(command.getType().name());
          Department saved = departments.save(
              parent.openChild("org-" + UUID.randomUUID(), command.getName(), child, maintenance));
          return savedView(actor, saved.id());
        });
  }

  /** 改名保留既有组织身份并返回真实人数和当前删除能力。 */
  @Override
  public DepartmentResult rename(String header, Long id, RenameDepartmentCommand command) {
    return writes.scoped(
        header,
        identity -> {
          User actor = person(identity);
          OrganizationFacts facts = scope.facts();
          Department node = target(actor, facts, id);
          DepartmentMaintenance maintenance = new DepartmentMaintenance(actor, facts);
          return savedView(
              actor, departments.save(node.renameTo(command.getName(), maintenance)).id());
        });
  }

  /** 空且非可信根的部门才可标记删除，原来源外键保留。 */
  @Override
  public void delete(String header, Long id) {
    writes.scoped(
        header,
        identity -> {
          User actor = person(identity);
          OrganizationFacts facts = scope.facts();
          Department node = target(actor, facts, id);
          DepartmentMaintenance maintenance = new DepartmentMaintenance(actor, facts);
          OrganizationFacts.Usage usage = departments.usage(new Department.Key(id));
          departments.save(node.retire(usage, maintenance));
          return null;
        });
  }

  /** 读取当前有效人员以及固定角色级别。 */
  private User person(CurrentIdentity actor) {
    return users.find(new User.Key(actor.id())).orElseThrow(BusinessException::unauthorized);
  }

  /** 未获范围者不能通过ID试探范围外节点。 */
  private Department target(User actor, OrganizationFacts facts, Long id) {
    Long own = actor.department().id();
    if (!OrganizationPolicy.scope(facts, own).departmentIds().contains(id)) {
      if (OrganizationPolicy.global(facts, own)) {
        throw new BusinessException(404, "RESOURCE_NOT_FOUND", "部门不存在");
      }
      throw BusinessException.scopeDenied();
    }
    return facts.departments().stream()
        .filter(node -> node.id().equals(id))
        .findFirst()
        .orElseThrow(BusinessException::scopeDenied);
  }

  /** 保存后用同一事务最新状态装配写响应。 */
  private DepartmentResult savedView(User actor, Long id) {
    return view.build(actor, scope.facts()).tree().stream()
        .filter(row -> id.equals(row.getId()))
        .findFirst()
        .orElseThrow(BusinessException::scopeDenied);
  }
}
