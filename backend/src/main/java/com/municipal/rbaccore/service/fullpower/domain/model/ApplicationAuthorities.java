package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 当前应用的授权对象向目录读取登记范围，再按当前持有的权限回答查询。 */
public final class ApplicationAuthorities {
  /** 由应用层连接同一事务中的目录和授权事实，不让领域依赖协议对象。 */
  public interface Directory {
    /** 读取本应用的全部 API 权限短码。 */
    Set<String> registered(String system);
  }

  private final Set<String> registered;
  private final List<String> granted;

  /** 只保留本次身份确实拥有且属于目标应用目录的短码。 */
  public ApplicationAuthorities(
      String system, List<String> visible, Directory directory) {
    this.registered = Set.copyOf(directory.registered(system));
    this.granted = visible.stream().filter(registered::contains).distinct().sorted().toList();
  }

  /** 返回当前可用全局权限的不可变有序集合。 */
  public List<String> granted() {
    return granted;
  }

  /** 未登记的短码与已登记但未授权的短码分别处理。 */
  public Optional<Boolean> check(String code) {
    if (registered.contains(code)) return Optional.of(granted.contains(code));
    return Optional.empty();
  }
}
