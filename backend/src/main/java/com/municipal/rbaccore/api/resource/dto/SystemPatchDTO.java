package com.municipal.rbaccore.api.resource.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.municipal.rbaccore.service.port.resource.UpdateSystemCommand;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 修改应用名称、入口地址或启用状态。 */
@Getter
@Setter
@CopyTo(UpdateSystemCommand.class)
public class SystemPatchDTO {
  @Size(max = 191)
  @Pattern(regexp = "(?s).*\\S.*")
  @JsonSetter(nulls = Nulls.FAIL)
  private String name;

  @JsonSetter(nulls = Nulls.FAIL)
  private Boolean enabled;

  /** 至少指定一项可修改内容，不把空对象当成成功写入。 */
  @AssertTrue(message = "至少提供一项应用修改")
  @com.fasterxml.jackson.annotation.JsonIgnore
  public boolean isChangePresent() {
    return name != null || enabled != null || entryUrl != null;
  }

  @Size(max = 512)
  @JsonSetter(nulls = Nulls.FAIL)
  private String entryUrl;

  /** 无地址时应用仍可登录，非空地址用于工作台跳转和跨域来源校验。 */
  @AssertTrue(message = "应用地址须为不含凭据和片段的 HTTP 或 HTTPS 地址")
  @com.fasterxml.jackson.annotation.JsonIgnore
  public boolean isEntryUrlValid() {
    return ApplicationAddress.valid(entryUrl);
  }
}
