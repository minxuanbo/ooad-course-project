package com.municipal.rbaccore.api.onboarding.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/** 提交配置草稿，不改变应用启用状态。 */
public record OnboardingCompleteDTO(
    @NotNull
    @Valid
    OnboardingPlanDTO plan) {}
