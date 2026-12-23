package com.municipal.rbaccore.service.fullpower.domain.repository;

import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationConfiguration;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import java.util.Optional;

/** 应用配置对象仓储只使用领域对象和JDK容器。 */
public interface ApplicationConfigurationRepository {
  /** 提前确认目标应用身份，无需加载完整配置。 */
  Optional<ApplicationSystem> findSystem(ApplicationSystem.Key key);

  /** 从当前库装配应用目录、权限及本应用角色子集。 */
  Optional<ApplicationConfiguration> find(ApplicationSystem.Key key);

  /** 保存领域已验证的配置，保留其他应用的关联与所有人员角色。 */
  void save(ApplicationConfiguration value);

  /** 只变更现有应用的入口，保持登录定义和授权不变。 */
  void changeEntry(ApplicationSystem.Key key, ApplicationConfiguration.Entry entry);
}
