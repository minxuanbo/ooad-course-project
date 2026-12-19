package com.municipal.rbaccore.service.functional.core;

import java.util.List;

/** 依据登录标识的当前命中集合决定能否替换资料，不依赖仓储或会话。 */
public final class ProfileChanges {
  private ProfileChanges() {}

  /** 手机号可以重复命中本账号的工号或原手机号，不能命中任何其他账号。 */
  public static boolean phoneAvailable(Long targetId, List<Long> matchingAccounts) {
    return matchingAccounts.stream().allMatch(targetId::equals);
  }
}
