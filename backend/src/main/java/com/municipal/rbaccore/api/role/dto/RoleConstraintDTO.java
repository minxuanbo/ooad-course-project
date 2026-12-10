package com.municipal.rbaccore.api.role.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

/** 授权约束的共同请求字段，具体类型的参数由规则定义校验。 */
@Getter
@Setter
@CopyTo(RoleConstraintUseCase.Definition.class)
public class RoleConstraintDTO {
  @NotBlank
  @Size(max = 100)
  private String name;

  @NotNull
  private RoleConstraintUseCase.Relation relation;

  @NotBlank
  @Pattern(regexp = "[A-Z][A-Z0-9_]{0,39}")
  private String type;

  @NotNull
  @Size(min = 1, max = 64)
  private List<
      @NotNull
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long> memberIds;

  @Size(max = 64)
  private List<
      @NotNull
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long> requiredIds;

  @Min(0)
  @Max(64)
  private Integer minimum;

  @Min(1)
  @Max(64)
  private Integer maximum;

  /** 区分触发成员和必需成员，并拒绝重复编号。 */
  @JsonIgnore
  @AssertTrue(message = "规则成员不能重复或同时属于触发成员与必需成员")
  public boolean isDistinctMembership() {
    if (memberIds == null) {
      return true;
    }
    Set<Long> ids = new HashSet<>(memberIds);
    return ids.size() == memberIds.size()
        && (requiredIds == null || requiredIds.stream().allMatch(ids::add));
  }

  /** 基数下限与上限同时存在时保持有序。 */
  @JsonIgnore
  @AssertTrue(message = "基数下限不得超过上限")
  public boolean isOrderedBounds() {
    return minimum == null || maximum == null || minimum <= maximum;
  }
}
