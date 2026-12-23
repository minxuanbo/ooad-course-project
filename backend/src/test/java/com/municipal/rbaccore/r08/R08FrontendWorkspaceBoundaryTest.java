package com.municipal.rbaccore.r08;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.TestProjectPaths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 校验正式管理端保留现行工作台入口。 */
class R08FrontendWorkspaceBoundaryTest {
  private static final Path ROOT = TestProjectPaths.repository();

  /** 旧前端失效入口删除，归档按钮与登录后提示假设不再出现。 */
  @Test
  @DisplayName("TC-R08 正式前端保留整改入口并排除旧演示业务入口")
  void R08_FrontendExcludesLegacyBusinessWorkspaces() {
    for (String absent :
        List.of(
            "frontend/src/pages/Portal.vue",
            "frontend/src/pages/System.vue",
            "frontend/src/pages/Organizations.vue",
            "frontend/src/pages/Management.vue",
            "frontend/src/components/Handover.vue",
            "frontend/src/components/ManagementGrants.vue",
            "frontend/src/components/RoleManagementEditor.vue",
            "frontend/src/components/RoleEditor.vue")) {
      assertFalse(Files.exists(ROOT.resolve(absent)), absent + " 应已删除");
    }
    assertTrue(Files.exists(ROOT.resolve("frontend/src/pages/Login.vue")));
    assertTrue(Files.exists(ROOT.resolve("frontend/src/pages/AuditLogs.vue")));
    assertTrue(Files.exists(ROOT.resolve("frontend/tests/r43-prototype.test.mjs")));
  }
}
