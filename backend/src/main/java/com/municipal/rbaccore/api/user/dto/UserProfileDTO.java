package com.municipal.rbaccore.api.user.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.municipal.rbaccore.service.port.user.UpdateProfileCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 三个键都须显式提交，防止省略字段时意外清空原手机号或岗位。 */
@CopyTo(UpdateProfileCommand.class)
public record UserProfileDTO(
    @JsonProperty(required = true)
    @NotBlank
    @Size(max = 100)
    String name,
    @JsonProperty(required = true)
    @Size(max = 32)
    String phone,
    @JsonProperty(required = true)
    @Size(max = 191)
    String position) {
  /** 统一去除首尾空白，手机号保留前导零，空白可选项表示清除。 */
  public UserProfileDTO {
    name = name == null ? null : name.strip();
    phone = optionalText(phone);
    position = optionalText(position);
  }

  /** 与人员资料持久化使用相同的空值表示。 */
  private static String optionalText(String value) {
    if (value == null) return null;
    // 与实体的 trim 规则一致，避免查重后再次裁剪导致登录标识变化。
    String normalized = value.strip().trim();
    return normalized.isBlank() ? null : normalized;
  }
}
