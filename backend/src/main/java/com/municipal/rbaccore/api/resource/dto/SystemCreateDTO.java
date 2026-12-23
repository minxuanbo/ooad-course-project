package com.municipal.rbaccore.api.resource.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.municipal.rbaccore.service.port.resource.CreateSystemCommand;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 登记应用的标识、名称和可选地址，不接受客户端预授权限。 */
@Getter
@Setter
@CopyTo(CreateSystemCommand.class)
public class SystemCreateDTO {
  @NotBlank
  @Size(max = 100)
  @Pattern(regexp = "[a-z0-9][a-z0-9_-]*")
  private String code;

  @NotBlank
  @Size(max = 191)
  private String name;

  @Size(max = 512)
  private String entryUrl;

  /** 无地址时应用仍可登录，非空地址用于工作台跳转和跨域来源校验。 */
  @AssertTrue(message = "应用地址须为不含凭据和片段的 HTTP 或 HTTPS 地址")
  @com.fasterxml.jackson.annotation.JsonIgnore
  public boolean isEntryUrlValid() {
    return ApplicationAddress.valid(entryUrl);
  }
}
