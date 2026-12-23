package com.municipal.rbaccore.service.port.configuration;

import java.util.List;

/** 各实现独立维护应用资源和权限。 */
public interface ApplicationConfigurationUseCase {
  /** 读取当前配置及并发指纹。 */
  ApplicationConfigurationSnapshot snapshot(String header, Long id);

  /** 解析OpenAPI并只读预览，导入不会授予角色。 */
  List<ApplicationConfigurationPlan.Api> preview(String header, Long id, String document);

  /** 锁后校验配置并保存，保持原有启用状态。 */
  ApplicationConfigurationSnapshot save(String header, Long id, ApplicationConfigurationPlan plan);

  /** MVC解析之前检查身份及实际API。 */
  void checkTarget(String header, Long id);
}
