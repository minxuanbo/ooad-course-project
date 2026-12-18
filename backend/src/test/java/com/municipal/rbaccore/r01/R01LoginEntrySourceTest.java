package com.municipal.rbaccore.r01;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.TestProjectPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 校验工号、手机号登录在交付源码中的入口。 */
class R01LoginEntrySourceTest {
  private static final Path ROOT = TestProjectPaths.repository();

  /** 工号/手机号双入口保留，不能为清理旧注册表取消手机号登录。 */
  @Test
  @DisplayName("TC-R01 登录双入口与手机号登录保留")
  void R01_LoginDualEntryIsPreserved() throws IOException {
    String loginPage =
        Files.readString(ROOT.resolve("frontend/src/pages/Login.vue"), StandardCharsets.UTF_8);
    assertTrue(loginPage.contains("工号或手机号"));
    String importConfig =
        Files.readString(
            ROOT.resolve("backend/src/main/resources/application-core-import.yml"),
            StandardCharsets.UTF_8);
    assertFalse(importConfig.contains("employee_no"));
    // 新用户模型只保存一份工号(username)，User实体不声明第二工号字段。
    String userModel =
        Files.readString(
            ROOT.resolve(
                "backend/src/main/java/com/municipal/rbaccore/infrastructure/persistence/entity/UserEntity.java"),
            StandardCharsets.UTF_8);
    assertFalse(Arrays.stream(userModel.split("\n")).anyMatch(line -> line.contains("employeeNo")));
  }
}
