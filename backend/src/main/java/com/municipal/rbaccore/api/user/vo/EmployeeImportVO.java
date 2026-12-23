package com.municipal.rbaccore.api.user.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase;
import java.util.List;

/** 批量导入预检只返回汇总与错误行，不回显完整表格。 */
public record EmployeeImportVO(int total, int valid, List<Problem> errors) {
  /** 表格原行号及需要更正的首个问题。 */
  @CopyFrom(EmployeeImportUseCase.Problem.class)
  public record Problem(int row, String username, String message) {}

  /** 确认全部写入后的新增人数。 */
  public record Result(int created) {}
}
