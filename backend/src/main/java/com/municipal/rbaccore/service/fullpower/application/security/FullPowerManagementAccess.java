package com.municipal.rbaccore.service.fullpower.application.security;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerRequestAccess;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerScope;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 角色、资源和日志的全局根门禁。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FullPowerManagementAccess implements ManagementAccessUseCase {
  private final FullPowerRequestAccess requests;
  private final FullPowerScope scope;

  /** 实际API和可信共同根同时成立才允许访问。 */
  @Override
  public CurrentIdentity require(String header) {
    CurrentIdentity actor = requests.require(header);
    if (!OrganizationPolicy.global(scope.facts(), actor.departmentId())) {
      throw BusinessException.scopeDenied();
    }
    return actor;
  }
}
