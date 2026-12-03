package com.municipal.rbaccore.api.role.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.role.RolePermissionsResult;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** 按ID排序的完整直接权限集合。 */
@Getter
@Setter
@CopyFrom(RolePermissionsResult.class)
public class RolePermissionsVO {
  private Long roleId;
  private List<Long> ids;

  @CopyFrom.Exclude(RolePermissionsResult.class)
  private List<Item> items;

  /** 每条已选关系的业务标签，方法和路径由资源端点提供。 */
  @CopyFrom(RolePermissionsResult.Item.class)
  public record Item(Long id, Long systemId, String name, PermissionType type, Boolean login) {}
}
