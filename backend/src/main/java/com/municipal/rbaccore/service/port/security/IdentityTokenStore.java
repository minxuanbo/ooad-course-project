package com.municipal.rbaccore.service.port.security;

/** 不持久化的身份索引支撑，不保存业务权限快照。 */
public interface IdentityTokenStore {

  /** 必须先开始登录，再读取账号并验证密码，防止过期的密码校验结果被用于签发。 */
  LoginAttempt beginLogin();

  /** 绑定本次登录开始时的凭据版本，管理员与外部应用共用同一签发边界。 */
  interface LoginAttempt {
    /** 仅在凭据和应用准入检查通过且期间未改密时签发。 */
    String issue(Long userId, String system);
  }

  /** 读取有效身份标识，失败关闭。 */
  Long require(String header);

  /** 读取与应用受众匹配的有效身份，其他系统的令牌不能混用。 */
  Long requireForSystem(String header, String system);

  /** 读取有效令牌绑定的应用受众，拒绝失效令牌。 */
  String system(String header);

  /** 幂等撤销身份。 */
  void revoke(String header);

  /** 返回身份有效期秒数。 */
  long expiresIn();

  /** 仅在当前改密事务成功提交后，撤销该用户在各受众下的已签发令牌。 */
  void revokeUserAfterCommit(Long userId);

  /** 应用登记删除提交后撤销该受众全部会话，防止同码新应用接受旧会话。 */
  void revokeApplicationAfterCommit(String system);
}
