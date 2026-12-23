package com.municipal.rbaccore.r09;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.DepartmentTree;
import com.municipal.rbaccore.service.functional.core.DepartmentTree.Node;
import com.municipal.rbaccore.service.functional.core.DepartmentTree.Row;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证从指定根按编号先序展示并汇总人数，空的非叶节点仍不可删除。 */
class R09FunctionalDepartmentTreeTest {

  /** 从指定根按编号先序展示并汇总人数，空的非叶节点仍不可删除。 */
  @Test
  @DisplayName("TC-R09 从指定根按编号先序展示并汇总人数，空的非叶节点仍不可删除")
  void R09_DepartmentTree() {
    List<Node> nodes = List.of(new Node(3L, 1L, 0), new Node(4L, 2L, 2),
        new Node(1L, 8L, 1), new Node(2L, 1L, 0), new Node(5L, 3L, 0));
    assertThat(DepartmentTree.project(1L, nodes)).containsExactly(
        new Row(1L, null, 3, false), new Row(2L, 1L, 2, false),
        new Row(4L, 2L, 2, false), new Row(3L, 1L, 0, false), new Row(5L, 3L, 0, true));
    assertThat(DepartmentTree.project(8L, List.of())).isEmpty();
  }
}
