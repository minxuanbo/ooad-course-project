package com.municipal.rbaccore.api.configuration.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan;
import java.util.List;

/** 应用配置页返回模型与请求DTO分离，不泄漏持久化实体。 */
public record ApplicationConfigurationPlanVO(
    String baseFingerprint,
    String entryUrl,
    String loginPermissionCode,
    List<ApiVO> apis,
    List<PermissionVO> permissions,
    List<GrantVO> roleGrants) {
  /** 已登记或待发布接口的展示值。 */
  @CopyFrom(ApplicationConfigurationPlan.Api.class)
  public record ApiVO(String method, String path, Boolean enabled) {}

  /** 同应用权限和显式关联。 */
  @CopyFrom(ApplicationConfigurationPlan.Permission.class)
  public record PermissionVO(
      String code,
      String name,
      String type,
      String parentCode,
      Boolean enabled,
      List<String> apiKeys) {}

  /** 角色在当前应用下的权限子集。 */
  @CopyFrom(ApplicationConfigurationPlan.Grant.class)
  public record GrantVO(Long roleId, List<String> permissionCodes) {}
}
