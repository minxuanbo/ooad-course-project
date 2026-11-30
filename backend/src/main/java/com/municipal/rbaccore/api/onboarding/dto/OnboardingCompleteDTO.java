package com.municipal.rbaccore.api.onboarding.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/** 支持独立保存和开放登录，兼容使用两项确认的原发布请求。 */
public record OnboardingCompleteDTO(
    @NotNull
    @Valid
    OnboardingPlanDTO plan,
    Boolean businessConfirmed,
    Boolean revocationConfirmed,
    Boolean activate) {
  /** 明确传入的开放决定优先，旧发布请求须同时确认两项。 */
  @AssertTrue(message = "请指定是否开放登录，或提供旧发布请求的两项确认")
  @JsonIgnore
  public boolean isPublicationModeValid() {
    return activate != null
        || (Boolean.TRUE.equals(businessConfirmed) && Boolean.TRUE.equals(revocationConfirmed));
  }
}
