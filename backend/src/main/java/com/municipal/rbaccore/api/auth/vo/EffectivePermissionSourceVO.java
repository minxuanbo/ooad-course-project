package com.municipal.rbaccore.api.auth.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionSource;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 有效权限的来源角色及状态。 */
@Getter
@Setter
@NoArgsConstructor
@CopyFrom(EffectivePermissionSource.class)
public class EffectivePermissionSourceVO {
  private Long roleId;
  private String roleCode;
  private String roleName;
  private Boolean roleEnabled;
  private Long assignedRoleId;
  private String assignedRoleName;
  private Boolean inherited;
}
