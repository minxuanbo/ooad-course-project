package com.municipal.rbaccore.service.port.user;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 人员管理目录的分页条目，提供职位、电话号码和角色摘要。 */
@Getter
@Setter
@NoArgsConstructor
public class UserResult {
  private Long id;
  private String username;
  private String name;
  private String position;
  private String phone;
  private Boolean writable;
  private java.util.List<com.municipal.rbaccore.service.port.role.RoleResult> roles;
  private Long departmentId;
  private String departmentName;
  private Boolean enabled;
}
