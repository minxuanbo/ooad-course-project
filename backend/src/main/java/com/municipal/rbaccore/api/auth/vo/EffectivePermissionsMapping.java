package com.municipal.rbaccore.api.auth.vo;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.resource.vo.SystemVO;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionResult;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionSource;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;

/** 本人及人员详情共用同一HTTP映射，列表元素由生成的映射逐项复制。 */
public final class EffectivePermissionsMapping {
  private EffectivePermissionsMapping() {}

  /** 将同一次权限查询的结果转换为接口视图。 */
  public static EffectivePermissionsVO view(EffectivePermissionsResult result) {
    return new EffectivePermissionsVO(
        result.permissions().stream().map(EffectivePermissionsMapping::permission).toList(),
        result.roles().stream().map(EffectivePermissionsMapping::source).toList(),
        result.applications().stream()
            .map(system -> CloneFactory.copy(new SystemVO(), system))
            .toList());
  }

  /** 显式映射不同元素类型的来源列表。 */
  private static EffectivePermissionVO permission(EffectivePermissionResult result) {
    EffectivePermissionVO view = CloneFactory.copy(new EffectivePermissionVO(), result);
    view.setSources(result.getSources().stream().map(EffectivePermissionsMapping::source).toList());
    return view;
  }

  /** 角色状态与业务标识均来自服务端。 */
  private static EffectivePermissionSourceVO source(EffectivePermissionSource source) {
    return CloneFactory.copy(new EffectivePermissionSourceVO(), source);
  }
}
