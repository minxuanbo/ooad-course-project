package com.municipal.rbaccore.service.port.auth;

import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 实际有效权限按应用组织，携带来源角色及状态，不扩展父级导航的授权含义。 */
@Getter
@Setter
@NoArgsConstructor
public class EffectivePermissionResult {
  private Long id;
  private Long systemId;
  private String systemCode;
  private String systemName;
  private Boolean systemEnabled;
  private Long parentId;
  private PermissionType type;
  private String code;
  private String name;
  private Boolean login;
  private String navigationMenu;
  private List<EffectivePermissionSource> sources;
}
