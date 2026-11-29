package com.municipal.rbaccore.r12;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.api.resource.dto.SystemQueryDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证应用分页搜索的可选关键字归一化。 */
class R12ApplicationQueryBoundaryTest {
  /** 缺省搜索不变成字符串，实际搜索才清理首尾空白。 */
  @Test
  @DisplayName("TC-R12 应用可选搜索保留null并规范化非空值")
  void R12_OptionalSearchPreservesNull() {
    SystemQueryDTO query = new SystemQueryDTO();
    query.setQ(null);
    assertNull(query.getQ());
    query.setQ("  app  ");
    assertEquals("app", query.getQ());
  }
}
