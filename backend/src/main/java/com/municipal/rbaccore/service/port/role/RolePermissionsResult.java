package com.municipal.rbaccore.service.port.role;

import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.List;
import lombok.Getter;

/** 已保存的直接权限，包括供清理的停用项，不补父级或子节点。 */
@Getter
public class RolePermissionsResult {
  private final Long roleId;
  private final List<Long> ids;
  private final List<Item> items;

  /** 业务标签和已保存 ID 来自同一组有序直接关系。 */
  public RolePermissionsResult(Long roleId, List<Item> items) {
    this.roleId = roleId;
    this.items = List.copyOf(items);
    this.ids = this.items.stream().map(Item::id).toList();
  }

  /** 供只读摘要使用的权限名称、类别及准入标记。 */
  public record Item(Long id, Long systemId, String name, PermissionType type, Boolean login) {}
}
