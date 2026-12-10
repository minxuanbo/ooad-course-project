package com.municipal.rbaccore.service.fullpower.application.department;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerDepartmentView;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerScope;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.department.OverviewResult;
import com.municipal.rbaccore.service.port.department.OverviewUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.user.DepartmentResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 从公司根聚合全组织人数和分布，日志由独立权限控制。 */
@Service
@RequiredArgsConstructor
public class FullPowerOverviewService implements OverviewUseCase {
  private final AuthenticationUseCase authentication;
  private final UserRepository users;
  private final FullPowerScope scope;
  private final FullPowerDepartmentView departments;

  /** 人数和直接下级分布来自一份组织及人数快照。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public OverviewResult overview(String header) {
    User actor =
        users
            .find(new User.Key(authentication.require(header).id()))
            .orElseThrow(BusinessException::unauthorized);
    OrganizationFacts facts = scope.facts();
    FullPowerDepartmentView.View view = departments.build(actor, facts, facts.trustedRootId());
    DepartmentResult root = view.tree().getFirst();
    OverviewResult result = CloneFactory.copy(new OverviewResult(), root);
    result.setDepartmentId(root.getId());
    result.setDepartmentName(root.getName());
    result.setEnabledUsers(view.enabled());
    result.setDisabledUsers(root.getTotalUsers() - view.enabled());
    result.setTotalDepartments(view.tree().size());
    result.setDistribution(
        view.tree().stream().filter(node -> root.getId().equals(node.getParentId())).toList());
    return result;
  }
}
