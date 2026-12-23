package com.municipal.rbaccore.api.user.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.service.port.user.CreateUserCommand;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import lombok.Getter;
import lombok.Setter;

/** 新增员工输入，口令只在服务端一次性哈希，响应与日志不返回口令或手机号。 */
@Getter
@Setter
@CopyTo(CreateUserCommand.class)
public class UserCreateDTO {
  @NotBlank
  @Size(max = 100)
  private String username;

  @NotBlank
  @Size(max = 100)
  private String name;

  @NotNull
  @Positive
  @Max(ApiLimits.MAX_ID)
  private Long departmentId;

  @NotBlank
  private String password;

  @Size(max = 32)
  private String phone;

  @Size(max = 191)
  private String position;

  /** BCrypt 的输入上限按 UTF-8 字节计算，原始口令不去空白。 */
  @JsonIgnore
  @AssertTrue(message = "初始口令不得超过 72 个 UTF-8 字节")
  public boolean isPasswordLengthValid() {
    return validInitialPassword(password);
  }

  /** 单建与批量导入共享口令边界，不截断多字节字符。 */
  public static boolean validInitialPassword(String password) {
    return password != null && !password.isBlank() && password.getBytes(StandardCharsets.UTF_8).length <= 72;
  }

  /** 工号先去首尾空白，再执行长度与唯一性校验。 */
  public void setUsername(String username) {
    this.username = username == null ? null : username.trim();
  }

  /** 姓名去首尾空白，不接受空白姓名。 */
  public void setName(String name) {
    this.name = name == null ? null : name.trim();
  }

  /** 手机号去首尾空白，空白手机号不参与唯一性检查。 */
  public void setPhone(String phone) {
    this.phone = phone == null || phone.isBlank() ? null : phone.trim();
  }
}
