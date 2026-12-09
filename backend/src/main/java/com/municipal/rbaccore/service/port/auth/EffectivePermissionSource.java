package com.municipal.rbaccore.service.port.auth;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 有效权限的来源角色，状态显式提供，不按角色名称推断授权。 */
@Getter
@Setter
@NoArgsConstructor
public class EffectivePermissionSource {
  private Long roleId;
  private String roleCode;
  private String roleName;
  private Boolean roleEnabled;
  private Long assignedRoleId;
  private String assignedRoleName;
  private Boolean inherited;
}
