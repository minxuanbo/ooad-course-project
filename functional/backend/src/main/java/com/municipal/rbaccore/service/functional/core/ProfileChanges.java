package com.municipal.rbaccore.service.functional.core;

import java.util.List;

/** 依据登录标识的当前命中集合决定能否替换资料，不依赖仓储或会话。 */
public final class ProfileChanges {
  private ProfileChanges() {}

  /** 手机号可以重复命中本账号的工号或原手机号，不能命中任何其他账号。 */
  public static boolean phoneAvailable(Long targetId, List<Long> matchingAccounts) {
    return matchingAccounts.stream().allMatch(targetId::equals);
  }

  /** 新员工的登录标识及发生冲突时应提示的字段。 */
  public record Identifier(String value, String field) {}

  /** 先查工号，再查不同的非空手机号，两个字段共用唯一性空间。 */
  public static List<Identifier> identifiers(String username, String phone) {
    Identifier account = new Identifier(username.trim(), "工号");
    String mobile = phone == null ? "" : phone.trim();
    return mobile.isBlank() || mobile.equals(account.value())
        ? List.of(account)
        : List.of(account, new Identifier(mobile, "手机号"));
  }
}
