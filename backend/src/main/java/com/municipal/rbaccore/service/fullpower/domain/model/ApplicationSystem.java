package com.municipal.rbaccore.service.fullpower.domain.model;

/** 授权关联归属的系统与它当前的启用状态。 */
public record ApplicationSystem(
    Long id, String code, String name, boolean enabled, Connection connectionStatus) {
  public static final String CODE_RBAC = "rbac";

  /** 保留接入枚举兼容既有目录和客户端，运行通行需同时满足启用与已接入。 */
  public enum Connection {
    PENDING,
    CONNECTED
  }

  /** 既有明确接入目录的构造入口，旧调用保持原有已接入语义。 */
  public ApplicationSystem(Long id, String code, String name, boolean enabled) {
    this(id, code, name, enabled, Connection.CONNECTED);
  }

  /** 只有显式完成接入的应用才可用于登录及API鉴权。 */
  public boolean connected() {
    return connectionStatus == Connection.CONNECTED;
  }

  /** 判断是否为RBAC管理受众，不限制数据库登记的其他应用目录。 */
  public boolean isRbac() {
    return CODE_RBAC.equals(code);
  }

  /** 应用资料和可用性保持同一身份；空字段不覆盖既有事实。 */
  public ApplicationSystem revise(String changedName, Boolean available, Connection connection) {
    return new ApplicationSystem(
        id,
        code,
        changedName == null ? name : changedName.trim(),
        available == null ? enabled : available,
        connection == null ? connectionStatus : connection);
  }
}
