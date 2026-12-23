package com.municipal.rbaccore.r35;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.DirectoryImport;
import com.municipal.rbaccore.service.functional.core.DirectoryImport.Node;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.importing.ImportPlan.Organization;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证按父级依赖排列组织，跳过合并行，缺失父级或成环时不生成部分计划。 */
class R35FunctionalDirectoryPlanTest {

  /** 按父级依赖排列组织，跳过合并行，缺失父级或成环时不生成部分计划。 */
  @Test
  @DisplayName("TC-R35 按父级依赖排列组织，跳过合并行，缺失父级或成环时不生成部分计划")
  void R35_DirectoryPlan() {
    Organization root = new Organization(1, " 总部 ", "", "", "总部", "a");
    Organization branch = new Organization(2, "分公司", "", " 总部 ", "分公司", "b");
    Organization unit = new Organization(3, "部门", "", "分公司", "部门", "c");
    Organization project = new Organization(4, "项目部", "", "部门", "项目部", "d");
    Organization merged = new Organization(5, "领导", "", "总部", "总部", "a");
    assertThat(DirectoryImport.plan(List.of(unit, branch, root, merged, project), "总部")).contains(
        List.of(new Node("a", "总部", "", DepartmentType.HEADQUARTERS),
            new Node("b", "分公司", "总部", DepartmentType.COMPANY),
            new Node("c", "部门", "分公司", DepartmentType.DEPARTMENT),
            new Node("d", "项目部", "部门", DepartmentType.PROJECT)));
    assertThat(DirectoryImport.plan(List.of(root, project), "总部")).isEmpty();
    Organization cycle = new Organization(6, "分公司", "", "部门", "分公司", "b");
    assertThat(DirectoryImport.plan(List.of(cycle, unit), "总部")).isEmpty();
  }
}
