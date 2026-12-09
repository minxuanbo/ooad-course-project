package com.municipal.rbaccore.api.auth.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionResult;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 有效权限按应用组织，携带应用启停及来源角色，不混入其他业务系统的目录。 */
@Getter
@Setter
@NoArgsConstructor
@CopyFrom(EffectivePermissionResult.class)
public class EffectivePermissionVO {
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

  @JsonInclude(JsonInclude.Include.NON_NULL)
  private String navigationMenu;

  @CopyFrom.Exclude(EffectivePermissionResult.class)
  private List<EffectivePermissionSourceVO> sources;
}
