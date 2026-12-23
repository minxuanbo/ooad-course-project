package com.municipal.rbaccore.service.ddd.domain.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** 员工登记批次由同一次提交的申请组成，校验结果决定能否整体生成新用户。 */
public record EmployeeBatch(List<Applicant> applicants) {
  /** 输入保留原行号，部门仅从当次允许的选项中解析。 */
  public record Applicant(
      int row, String username, String name, Department department,
      String phone, String position, String formatError) {
    /** 本行不同登录入口，同一账号允许两个入口取值相同。 */
    Set<User.LoginIdentity> identifiers() {
      User.LoginIdentity account = new User.LoginIdentity(username);
      return phone == null || phone.equals(username)
          ? Set.of(account) : Set.of(account, new User.LoginIdentity(phone));
    }

    /** 不把无效行或范围外的个人标识发送到人员仓储。 */
    String problem() {
      if (formatError != null) return formatError;
      if (department == null || department.deleted()) {
        return "所属部门无效或不在管理范围，请重新下载模板选择部门";
      }
      return null;
    }

    /** 每位员工单独取得口令哈希，不因岗位自动分配角色。 */
    User enroll(Supplier<String> passwordHash) {
      return new User(null, username, passwordHash.get(), name, phone, position, department, true, Set.of());
    }
  }

  /** 校验结果使用原始行号，不包含既有账号资料。 */
  public record Problem(int row, String username, String message) {}

  /** 批次内容在同一次检查中不可变。 */
  public EmployeeBatch {
    applicants = List.copyOf(applicants);
  }

  /** 向仓储批量核实的登录标识。 */
  public Set<User.LoginIdentity> identifiers() {
    Set<User.LoginIdentity> result = new HashSet<>();
    for (Applicant applicant : applicants) {
      if (applicant.problem() == null) result.addAll(applicant.identifiers());
    }
    return Set.copyOf(result);
  }

  /** 计算文件内重复、与现有账号冲突及无法定位部门的行。 */
  public Assessment assess(Set<User.LoginIdentity> occupied) {
    Set<User.LoginIdentity> seen = new HashSet<>();
    Set<User.LoginIdentity> repeated = new HashSet<>();
    for (Applicant applicant : applicants) {
      if (applicant.problem() != null) continue;
      for (User.LoginIdentity value : applicant.identifiers()) {
        if (!seen.add(value)) repeated.add(value);
      }
    }
    List<Problem> problems = new ArrayList<>();
    for (Applicant applicant : applicants) {
      String reason = applicant.problem();
      if (reason == null && applicant.identifiers().stream().anyMatch(repeated::contains)) {
        reason = "工号或手机号码与文件中其他行重复";
      }
      if (reason == null && applicant.identifiers().stream().anyMatch(occupied::contains)) {
        reason = "工号或手机号码已被其他账号使用";
      }
      if (reason != null) problems.add(new Problem(applicant.row(), applicant.username(), reason));
    }
    return new Assessment(List.copyOf(problems));
  }

  /** 结果绑定当前批次，错误行不会被跳过或局部接纳。 */
  public final class Assessment {
    private final List<Problem> problems;

    /** 校验结果只能由所属批次产生。 */
    private Assessment(List<Problem> problems) {
      this.problems = problems;
    }

    /** 全部错误按文件顺序返回。 */
    public List<Problem> problems() {
      return problems;
    }

    /** 校验不通过时拒绝创建任何账号。 */
    public List<User> enroll(Supplier<String> passwordHash) {
      if (!problems.isEmpty()) throw new IllegalStateException("当前批次尚有错误行");
      return applicants.stream().map(row -> row.enroll(passwordHash)).toList();
    }
  }
}
