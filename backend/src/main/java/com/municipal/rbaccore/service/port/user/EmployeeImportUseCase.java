package com.municipal.rbaccore.service.port.user;

import com.municipal.rbaccore.service.port.error.BusinessException;
import java.util.List;

/** 批量新增员工，预检和确认分别使用当次请求的文件与当前数据。 */
public interface EmployeeImportUseCase {
  /** 一行只报告首个问题，避免同一行重复扣减有效人数。 */
  record Problem(int row, String username, String message) {}

  /** 行号使用工作表原始行号，错误描述不包含其他员工资料。 */
  record Preview(int total, List<Problem> errors) {
    /** 只有空错误集合才允许提交。 */
    public void requireValid() {
      if (!errors.isEmpty()) {
        Problem first = errors.getFirst();
        throw BusinessException.bad(
            "第 " + first.row() + " 行：" + first.message() + "。未导入任何员工，请重新预检并更正。");
      }
    }
  }

  /** 下载仅包含可管理部门的导入模板。 */
  byte[] template(String header);

  /** 核对当次文件，预检不创建任何账号。 */
  Preview preview(String header, byte[] content);

  /** 重新核对文件、权限及范围，全部通过后一次提交，返回成功人数。 */
  int confirm(String header, byte[] content, String initialPassword);
}
