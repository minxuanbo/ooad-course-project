package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 当前受众的后端授权。通过目录获取短码定义，角色条件和实际路由均来自本次身份。 */
public final class ApplicationAuthorities {
  /** 由应用层连接同一事务中的目录和授权事实，不让领域依赖协议对象。 */
  public interface Directory {
    /** 读取受众登记的短码，停用的定义仍要阻止同名操作回退。 */
    Set<String> registered(String system);

    /** 查询早期接入声明的操作。 */
    Optional<Operation> find(String system, String name);
  }

  /** 兼容操作只在需要全局检查且条件角色命中时才要求路由授权。 */
  public record Operation(boolean required, Set<String> roles, boolean routeGranted) {
    /** 以操作适用的角色集合确定门禁。 */
    boolean allows(Set<String> sources) {
      return !required || (!roles.isEmpty() && roles.stream().noneMatch(sources::contains))
          || routeGranted;
    }
  }

  private final String system;
  private final Directory directory;
  private final Set<String> sources;
  private final Set<String> registered;
  private final List<String> granted;

  /** 只保留本次身份确实拥有且属于目标应用目录的短码。 */
  public ApplicationAuthorities(
      String system, List<String> visible, Set<String> sources, Directory directory) {
    this.system = system;
    this.directory = directory;
    this.sources = Set.copyOf(sources);
    this.registered = Set.copyOf(directory.registered(system));
    this.granted = visible.stream().filter(registered::contains).distinct().sorted().toList();
  }

  /** 返回当前可用全局权限的不可变有序集合。 */
  public List<String> granted() {
    return granted;
  }

  /** 已登记的短码按本次授权判断，只有非短码才查旧操作，未知标识独立返回。 */
  public Optional<Boolean> check(String code) {
    if (registered.contains(code)) return Optional.of(granted.contains(code));
    return directory.find(system, code).map(operation -> operation.allows(sources));
  }
}
