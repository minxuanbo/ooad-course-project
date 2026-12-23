package com.municipal.rbaccore.service.port.configuration;

import java.util.List;

/** 应用配置页请求与快照的协议值，不承担组织范围或业务一致性策略。 */
public record ApplicationConfigurationPlan(
    String baseFingerprint,
    String entryUrl,
    String loginPermissionCode,
    List<Api> apis,
    List<Permission> permissions,
    List<Grant> roleGrants) {
  /** 冻结输入集合，确保相同草稿和指纹可以重复校验。 */
  public ApplicationConfigurationPlan {
    apis = List.copyOf(apis);
    permissions = List.copyOf(permissions);
    roleGrants = List.copyOf(roleGrants);
  }

  /** 仅替换并发比较标记，内容不变。 */
  public ApplicationConfigurationPlan withFingerprint(String fingerprint) {
    return new ApplicationConfigurationPlan(
        fingerprint, entryUrl, loginPermissionCode, apis, permissions, roleGrants);
  }

  /** 一个稳定方法和路径标识的接口事实。 */
  public record Api(String method, String path, Boolean enabled) {
    /** 仅用于同应用草稿内引用，不是实际请求地址。 */
    public String key() {
      return method + " " + path;
    }
  }

  /** 权限编码稳定，父级和映射都用本应用自然键引用。 */
  public record Permission(
      String code,
      String name,
      String type,
      String parentCode,
      Boolean enabled,
      List<String> apiKeys) {
    /** 调用方后续修改请求列表不会改变已校验的关联。 */
    public Permission {
      apiKeys = List.copyOf(apiKeys);
    }
  }

  /** 本应用权限子集变更，不能借此改变人员角色或其他应用的权限。 */
  public record Grant(Long roleId, List<String> permissionCodes) {
    /** 调用方后续修改请求列表不会改变已校验的关联。 */
    public Grant {
      permissionCodes = List.copyOf(permissionCodes);
    }
  }
}
