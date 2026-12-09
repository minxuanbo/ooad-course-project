package com.municipal.rbaccore.api.role.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import lombok.Getter;
import lombok.Setter;

/** 角色定义、节点可用配置和来源归属摘要。 */
@Getter
@Setter
@CopyFrom(RoleResult.class)
public class RoleVO {
  private Long id;
  private String code;
  private String name;
  private Integer managementLevel;
  private Boolean enabled;
  private RoleType type;
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private Boolean departmentAvailabilityConfigured;
  private Long ownerDepartmentId;
  private String ownerDepartmentName;
  private Long applicationId;
  private String applicationName;
}
