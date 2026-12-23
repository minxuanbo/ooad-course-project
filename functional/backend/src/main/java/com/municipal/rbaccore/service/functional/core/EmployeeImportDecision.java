package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase.Preview;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase.Problem;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Directory;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Row;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 表格、可选部门和占用集合决定唯一预检结果，计算过程不访问数据库或编码口令。 */
public record EmployeeImportDecision(List<Row> rows, Directory directory, Map<String, Long> counts) {
  /** 两种构造入口都冻结调用方的列表、部门反查表和计数。 */
  public EmployeeImportDecision {
    rows = List.copyOf(rows);
    directory = new Directory(Map.copyOf(directory.ids()));
    counts = Map.copyOf(counts);
  }

  /** 只对格式正确且在管理范围内的输入统计冲突，单行重复标识只计一次。 */
  public EmployeeImportDecision(List<Row> rows, Directory directory) {
    this(rows, directory, rows.stream()
        .filter(row -> row.formatError() == null && directory.ids().containsKey(row.department()))
        .flatMap(row -> row.identifiers().stream())
        .collect(Collectors.toUnmodifiableMap(Function.identity(), value -> 1L, Long::sum)));
  }

  /** 返回数据库需要核实的所有不同标识。 */
  public Set<String> identifiers() {
    return counts.keySet();
  }

  /** 按原始顺序投影有问题的行，保留用户可定位的行号。 */
  public Preview evaluate(Set<String> occupied) {
    return new Preview(rows.size(), rows.stream()
        .flatMap(row -> problem(row, occupied)
            .map(message -> new Problem(row.row(), row.username(), message)).stream())
        .toList());
  }

  /** 每行只输出最先应修复的问题。 */
  private Optional<String> problem(Row row, Set<String> occupied) {
    return Optional.ofNullable(row.formatError())
        .or(() -> Optional.of(row).filter(value -> !directory.ids().containsKey(value.department()))
            .map(value -> "所属部门无效或不在管理范围，请重新下载模板选择部门"))
        .or(() -> row.identifiers().stream().filter(value -> counts.get(value) > 1)
            .findAny().map(value -> "工号或手机号码与文件中其他行重复"))
        .or(() -> row.identifiers().stream().filter(occupied::contains)
            .findAny().map(value -> "工号或手机号码已被其他账号使用"));
  }
}
