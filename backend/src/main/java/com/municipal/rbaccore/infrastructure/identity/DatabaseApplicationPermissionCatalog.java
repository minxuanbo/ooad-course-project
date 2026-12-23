package com.municipal.rbaccore.infrastructure.identity;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationProfileEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 登录资格和 API 权限编码均以当前数据库为准。 */
@Component
@RequiredArgsConstructor
@Transactional
public class DatabaseApplicationPermissionCatalog implements ApplicationPermissionCatalog {
  private final ApplicationProfileJpaRepository profiles;
  private final PermissionJpaRepository permissions;

  /** 仅列举当前受众登记的短码，是否具备权限仍由各策略按当前事实判断。 */
  @Override
  public Set<String> apiCodes(String system) {
    return permissions.applicationApiCodes(system);
  }

  /** 只投影有地址的应用，不向管理端返回其他接入资料。 */
  @Override
  public Map<Long, String> entryUrls(Collection<Long> ids) {
    Map<Long, String> entries = new HashMap<>();
    if (!ids.isEmpty()) {
      for (ApplicationProfileEntity profile : profiles.findAllById(ids)) {
        if (profile.getEntryUrl() != null)
          entries.put(profile.getSystemId(), profile.getEntryUrl());
      }
    }
    return entries;
  }

  /** 查询应用登记时固定的登录资格编码，未配置时返回空结果。 */
  @Override
  public Optional<String> loginPermission(String system) {
    return profiles.findBySystemCode(system).map(row -> row.getLoginPermissionCode());
  }
}
