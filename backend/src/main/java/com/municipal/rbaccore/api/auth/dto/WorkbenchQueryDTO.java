package com.municipal.rbaccore.api.auth.dto;

import cn.edu.xmu.clonefactory.CopyTo;
import com.municipal.rbaccore.service.port.auth.WorkbenchQuery;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 按应用名称或编码查找，限制单次返回数量和页码偏移。 */
@Getter
@Setter
@CopyTo(WorkbenchQuery.class)
public class WorkbenchQueryDTO {
  @Size(max = 100)
  private String q = "";

  @Min(0)
  @Max(10000000)
  private int page;

  @Min(1)
  @Max(100)
  private int size = 6;
}
