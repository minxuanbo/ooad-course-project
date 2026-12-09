package com.municipal.rbaccore.api.role.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.role.RoleHierarchyResult;
import java.util.List;

/** 展示直接配置和多层可达父角色。 */
public record RoleHierarchyVO(Long roleId, List<Parent> parents, List<Parent> ancestors) {
  /** 状态随当前角色定义返回，停用节点仍显示为已有配置。 */
  @CopyFrom(RoleHierarchyResult.Parent.class)
  public record Parent(Long id, String code, String name, Boolean enabled) {}
}
