package com.municipal.rbaccore.r41;

import com.municipal.rbaccore.service.functional.importing.FunctionalImportService;
import com.municipal.rbaccore.shared.ImportReadContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 通过本工程的导入服务核对非空库保护和组织依赖。 */
class R41FunctionalImportReadBoundaryTest extends ImportReadContractFixture {
  /** 即使只有组织或只有账号，也不能覆盖已有数据。 */
  @Test
  @DisplayName("TC-R41 目标库已有组织或账号时拒绝导入")
  void R41_ExistingOrganizationIsNotEmptyDatabase() {
    assertNonEmptyTargetRejected(FunctionalImportService::new);
  }

  /** 父节点须先保存，无法解析父级时不得生成来源记录。 */
  @Test
  @DisplayName("TC-R41 导入按父链重排且拒绝无法解析的组织计划")
  void R41_SortsParentsAndRejectsUnresolvedPlan() {
    assertOrganizationOrder(FunctionalImportService::new);
  }
}
