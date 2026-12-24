package com.municipal.rbaccore.shared;

import java.nio.file.Files;
import java.nio.file.Path;

/** 测试定位私有工作簿与仓库部署资料，不把数据复制进后端或镜像。 */
public final class TestProjectPaths {
  private TestProjectPaths() {}

  /** Maven从backend执行，工具从仓库根执行时返回同一仓库。 */
  public static Path repository() {
    Path current = Path.of("").toAbsolutePath().normalize();
    return Files.isDirectory(current.resolve("backend")) ? current : current.getParent();
  }

  /** 优先使用私有原件目录，兼容旧环境中手动放在仓库根的工作簿。 */
  public static Path sources() {
    String configured = System.getenv("RBAC_TEST_EXCEL_DIR");
    return configured == null || configured.isBlank() ? repository() : Path.of(configured);
  }
}
