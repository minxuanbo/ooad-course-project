package com.municipal.rbaccore.api.role.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.municipal.rbaccore.api.shared.ApiLimits;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.HashSet;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** 必须提交父角色完整列表，空列表表示删除所有直接继承关系。 */
@Getter
@Setter
public class RoleParentsDTO {
  @NotNull
  private List<
      @NotNull
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long> ids;

  /** 同一父角色不得在请求中重复出现。 */
  @JsonIgnore
  @AssertTrue(message = "父角色ID不能重复")
  public boolean isUniqueIds() {
    return ids == null || new HashSet<>(ids).size() == ids.size();
  }
}
