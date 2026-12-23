package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.EmployeeImportDecision;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase.Preview;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase.Problem;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Directory;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Row;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** R13 使用同一份员工表格，验证登录标识的占用情况如何影响批量新增的预检结果。 */
class R13FunctionalEmployeeImportDecisionTest {
  /** 不在范围或格式不合格的标识不参加查询，单人两个入口允许相同。 */
  @Test
  @DisplayName("TC-R13 预检只查有效行且不复用前次标识占用结果")
  void R13_checksOnlyEligibleIdentifiersAgainstEachSnapshot() {
    List<Row> rows = new ArrayList<>(List.of(
        new Row(2, "001", "甲", "本部", "001", ""),
        new Row(4, "002", "乙", "本部", "008", ""),
        new Row(5, "003", "丙", "其他", "001", ""),
        new Row(6, "004", "", "本部", "008", "")));
    EmployeeImportDecision decision = new EmployeeImportDecision(rows, new Directory(Map.of("本部", 7L)));
    rows.clear();
    assertEquals(Set.of("001", "002", "008"), decision.identifiers());
    Preview original = decision.evaluate(Set.of());
    assertEquals(4, original.total());
    assertEquals(List.of(5, 6), original.errors().stream().map(Problem::row).toList());
    Preview later = decision.evaluate(Set.of("008"));
    assertEquals(List.of(4, 5, 6), later.errors().stream().map(Problem::row).toList());
    assertEquals(original, decision.evaluate(Set.of()));
  }

  /** 预检申请形成后，调用者改写源目录不能改变同一批次的决定。 */
  @Test
  @DisplayName("TC-R13 预检批次冻结部门目录和计数")
  void R13_snapshotDirectory() {
    Map<String, Long> departments = new java.util.HashMap<>(Map.of("开发", 8L));
    Map<String, Long> counts = new java.util.HashMap<>(Map.of("001", 1L));
    EmployeeImportDecision batch = new EmployeeImportDecision(List.of(), new Directory(departments), counts);
    departments.clear();
    counts.clear();
    assertEquals(8L, batch.directory().ids().get("开发"));
    assertEquals(Set.of("001"), batch.identifiers());
  }
}
