package com.municipal.rbaccore.api.role.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.municipal.rbaccore.api.role.support.RoleText;
import com.municipal.rbaccore.service.port.role.CreateRoleCommand;
import com.municipal.rbaccore.service.port.role.RoleType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

/** 校验共享角色定义，部门可用关系由部门配置接口维护。 */
@Getter
@Setter
@CopyTo(CreateRoleCommand.class)
public class RoleCreateDTO {
  @NotBlank
  @Size(max = 100)
  @Setter(AccessLevel.NONE)
  private String code;

  @NotBlank
  @Size(max = 100)
  @Setter(AccessLevel.NONE)
  private String name;

  @NotNull
  private RoleType type = RoleType.GLOBAL_CUSTOM;

  @JsonSetter(nulls = Nulls.FAIL)
  @Null(message = "请在部门节点配置可用角色")
  private Long ownerDepartmentId;

  /** 内置角色与应用预置由首次初始化入口创建。 */
  @JsonIgnore
  @AssertTrue(message = "仅可创建自定义角色")
  public boolean isScopeValid() {
    return type == RoleType.DEPARTMENT_CUSTOM || type == RoleType.GLOBAL_CUSTOM;
  }

  /** 归一后的编码同时用于数据库判重和保存，不另做大小写转换。 */
  public void setCode(String code) {
    this.code = RoleText.strip(code);
  }

  /** 角色名称去首尾空白，不接受空白名称。 */
  public void setName(String name) {
    this.name = RoleText.strip(name);
  }
}
