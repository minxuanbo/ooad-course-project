package com.municipal.rbaccore.service.port.auth;

import lombok.Getter;
import lombok.Setter;

/** 仅传递校验和更新需要的两个口令，不提供人员编号或包含明文的字符串表示。 */
@Getter
@Setter
public class ChangePasswordCommand {
  private String oldPassword;
  private String newPassword;
}
