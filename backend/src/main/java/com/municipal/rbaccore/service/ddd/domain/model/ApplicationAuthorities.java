package com.municipal.rbaccore.service.ddd.domain.model;

import java.util.List;
import java.util.Set;

/** 当前应用的全局授权。目录决定短码含义，有效授权决定本次允许的子集。 */
public record ApplicationAuthorities(Set<String> registered, List<String> granted) {
  /** 固化同一读快照，拒绝未登记的菜单、按钮或其他应用的授权。 */
  public ApplicationAuthorities {
    registered = Set.copyOf(registered);
    granted = granted.stream().filter(registered::contains).distinct().sorted().toList();
  }

  /** 登记过的短码即使停用也不回退到同名的旧操作。 */
  public boolean recognizes(String code) {
    return registered.contains(code);
  }

  /** 单项判断与完整集合共用同一结果。 */
  public boolean allows(String code) {
    return granted.contains(code);
  }
}
