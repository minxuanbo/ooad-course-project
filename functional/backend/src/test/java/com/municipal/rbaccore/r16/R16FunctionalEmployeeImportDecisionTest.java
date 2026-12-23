package com.municipal.rbaccore.r16;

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

/** 用同一份表格快照比较不同占用事实，纯计算不依赖持久化或 HTTP 上下文。 */
class R16FunctionalEmployeeImportDecisionTest {
  /** 不在范围或格式不合格的标识不参加查询，单人两个入口允许相同。 */
  @Test
  @DisplayName("TC-R16 预检只查有效行且不复用前次标识占用结果")
  void R16_checksOnlyEligibleIdentifiersAgainstEachSnapshot() {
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
}
