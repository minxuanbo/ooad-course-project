package com.municipal.rbaccore.service.functional.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 将直属人数和上下级关系投影成连续子树，不修改输入节点。 */
public final class DepartmentTree {
  private DepartmentTree() {}

  /** 已限定查询范围的节点。 */
  public record Node(Long id, Long parent, long direct) {}

  /** 空节点要求没有员工也没有下级。 */
  public record Row(Long id, Long parent, long total, boolean empty) {}

  /** 只截断查询根的上级，按编号排列兄弟节点，避免逐节点全表扫描。 */
  public static List<Row> project(Long root, List<Node> nodes) {
    Map<Long, List<Node>> children = new HashMap<>();
    nodes.stream().sorted(Comparator.comparing(Node::id)).forEach(node -> {
      Long parent = root.equals(node.id()) ? null : node.parent();
      children.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(node);
    });
    List<Row> rows = new ArrayList<>();
    append(null, children, rows);
    return List.copyOf(rows);
  }

  /** 先预留当前节点的位置，累计直接子树的人数后填入不可变结果。 */
  private static long append(Long parent, Map<Long, List<Node>> children, List<Row> rows) {
    long sum = 0;
    for (Node node : children.getOrDefault(parent, List.of())) {
      int position = rows.size();
      rows.add(null);
      long total = node.direct() + append(node.id(), children, rows);
      rows.set(position, new Row(node.id(), parent, total, total == 0 && !children.containsKey(node.id())));
      sum += total;
    }
    return sum;
  }
}
