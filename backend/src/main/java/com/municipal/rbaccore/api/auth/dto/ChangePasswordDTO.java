package com.municipal.rbaccore.api.auth.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.municipal.rbaccore.service.port.auth.ChangePasswordCommand;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import lombok.Getter;
import lombok.Setter;

/** 口令保留首尾空白。确认值只在请求边界比较，不传入业务层。 */
@Getter
@Setter
@CopyTo(ChangePasswordCommand.class)
public class ChangePasswordDTO {
  @NotNull
  @Size(min = 1, max = 200)
  private String oldPassword;

  // 与浏览器 trim 和 OpenAPI 的非空白字符范围一致，包括不换行空格和 BOM。
  @NotNull
  @Size(min = 1, max = 72)
  @Pattern(regexp = "(?s).*[^\\p{Z}\\t-\\r\\uFEFF].*")
  private String newPassword;

  @NotNull
  @Size(min = 1, max = 72)
  private String confirmPassword;

  /** 按 BCrypt 的实际字节上限拒绝过长的新密码。 */
  @JsonIgnore
  @AssertTrue(message = "新密码不能超过 72 个 UTF-8 字节")
  public boolean isLengthValid() {
    return newPassword == null || newPassword.getBytes(StandardCharsets.UTF_8).length <= 72;
  }

  /** 两次输入必须逐字符相同。 */
  @JsonIgnore
  @AssertTrue(message = "两次输入的新密码不一致")
  public boolean isConfirmed() {
    return newPassword == null || newPassword.equals(confirmPassword);
  }
}
