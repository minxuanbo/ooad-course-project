package com.municipal.rbaccore.api.department.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.service.port.department.RenameDepartmentCommand;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

/** 部门补丁可改名或维护单个角色关系，一次只接收一种操作。 */
@Getter
@Setter
@CopyTo(RenameDepartmentCommand.class)
public class DepartmentRenameDTO {
  @JsonSetter(nulls = Nulls.FAIL)
  @Size(max = 100)
  private String name;

  @JsonSetter(nulls = Nulls.FAIL)
  @Positive
  @Max(ApiLimits.MAX_ID)
  private Long roleId;

  @JsonSetter(nulls = Nulls.FAIL)
  private Boolean roleAllowed;

  /** 避免半条关系和同一请求混入名称变更。 */
  @AssertTrue(message = "请选择修改部门名称或配置一个角色")
  @JsonIgnore
  public boolean isChangeValid() {
    if (name != null) return !name.isBlank() && roleId == null && roleAllowed == null;
    return roleId != null && roleAllowed != null;
  }

  /** 输入先去首尾空白，再执行长度验证及课程映射。 */
  public void setName(String name) {
    this.name = name == null ? null : name.trim();
  }
}
