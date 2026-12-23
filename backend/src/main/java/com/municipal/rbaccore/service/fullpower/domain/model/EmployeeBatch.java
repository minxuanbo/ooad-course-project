package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** 一个登记批次自行核实跨账号标识冲突，只有无误的整批申请可转为新员工。 */
public final class EmployeeBatch {
  private final List<Applicant> applicants;
  private final List<Problem> problems;
  private List<User> registered;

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

  /** 只向人员目录查询有效行的工号与手机号，批次自行完成冲突判定。 */
  public EmployeeBatch(List<Applicant> applicants,
      Function<Set<User.LoginIdentity>, Set<User.LoginIdentity>> lookup) {
    this.applicants = List.copyOf(applicants);
    Set<User.LoginIdentity> requested = new HashSet<>();
    Set<User.LoginIdentity> duplicates = new HashSet<>();
    for (Applicant applicant : this.applicants) {
      if (applicant.problem() != null) continue;
      for (User.LoginIdentity value : applicant.identifiers()) {
        if (!requested.add(value)) duplicates.add(value);
      }
    }
    Set<User.LoginIdentity> occupied = lookup.apply(Set.copyOf(requested));
    List<Problem> found = new ArrayList<>();
    for (Applicant applicant : this.applicants) {
      String reason = reason(applicant, duplicates, occupied);
      if (reason != null) found.add(new Problem(applicant.row(), applicant.username(), reason));
    }
    problems = List.copyOf(found);
  }

  /** 先检查申请自身，再核对批次内及库内的登录标识。 */
  private String reason(Applicant applicant, Set<User.LoginIdentity> duplicates,
      Set<User.LoginIdentity> occupied) {
    String problem = applicant.problem();
    if (problem != null) return problem;
    if (applicant.identifiers().stream().anyMatch(duplicates::contains)) {
      return "工号或手机号码与文件中其他行重复";
    }
    if (applicant.identifiers().stream().anyMatch(occupied::contains)) {
      return "工号或手机号码已被其他账号使用";
    }
    return null;
  }

  /** 返回不可变的预检结果。 */
  public List<Problem> problems() {
    return problems;
  }

  /** 只有尚未登记且全部合格的批次可以一次性转为待持久化的员工集合。 */
  public List<User> enroll(Supplier<String> passwordHash) {
    if (!problems.isEmpty() || registered != null) throw new IllegalStateException("批次不允许登记");
    registered = applicants.stream().map(row -> row.enroll(passwordHash)).toList();
    return registered;
  }
}
