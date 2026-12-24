package com.municipal.rbaccore.r35;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.infrastructure.excel.WorkbookImportPlanner;
import com.municipal.rbaccore.service.port.importing.ImportPlan;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 使用真实导入规划器验证演示数据，无需数据库或私有来源。 */
class R35DemoWorkbookTest {
  @TempDir
  Path directory;

  /** 新克隆的项目也能建立独立、完整的万人演示目录。 */
  @Test
  @DisplayName("TC-R35 合成数据可规划为 110 个部门及一万名员工")
  void R35_plansDemoWithoutOriginals() throws IOException {
    writeDemo(directory);
    ImportPlan plan = new WorkbookImportPlanner().read(directory);
    assertEquals(
        110, plan.organizations().stream().map(ImportPlan.Organization::targetCode).distinct().count());
    assertEquals(10000, plan.employees().size());
    assertEquals("总公司", plan.employees().getFirst().targetDepartment());
    assertEquals("DEMO010000", plan.employees().getLast().username());
    if (Boolean.getBoolean("rbac.exportDemo")) {
      exportDemo(TestProjectPaths.repository().resolve(".local/demo"));
    }
  }

  /** 重复导出不能覆盖或拼接上一次导入使用的工作簿。 */
  @Test
  @DisplayName("TC-R35 演示目录已存在时保留原始内容")
  void R35_keepsExistingDemo() throws IOException {
    Path existing = Files.createDirectory(directory.resolve("demo"));
    Path original = Files.writeString(existing.resolve(WorkbookImportPlanner.EMPLOYEE_FILE), "原始数据");
    assertThrows(FileAlreadyExistsException.class, () -> exportDemo(existing));
    assertEquals("原始数据", Files.readString(original));
  }

  /** 两个文件都复制完成后才发布演示目录，已有输入一律保留。 */
  private void exportDemo(Path output) throws IOException {
    if (Files.exists(output)) {
      throw new FileAlreadyExistsException(output.toString());
    }
    Files.createDirectories(output.getParent());
    Path staging = Files.createTempDirectory(output.getParent(), "demo-");
    try {
      for (String file : new String[] {
        WorkbookImportPlanner.ORGANIZATION_FILE, WorkbookImportPlanner.EMPLOYEE_FILE
      }) {
        Files.copy(directory.resolve(file), staging.resolve(file));
      }
      Files.move(staging, output);
    } finally {
      Files.deleteIfExists(staging.resolve(WorkbookImportPlanner.ORGANIZATION_FILE));
      Files.deleteIfExists(staging.resolve(WorkbookImportPlanner.EMPLOYEE_FILE));
      Files.deleteIfExists(staging);
    }
  }

  /** 仅构造虚构工号和组织。手机号留空，避免生成可能属于他人的联系方式。 */
  private static void writeDemo(Path target) throws IOException {
    try (SXSSFWorkbook organizations = new SXSSFWorkbook();
        SXSSFWorkbook employees = new SXSSFWorkbook()) {
      Sheet departments = organizations.createSheet("组织");
      append(departments, "部门名称", "部门经理", "上级部门");
      append(departments, "总公司", "", "");
      append(departments, "公司领导", "", "总公司");
      append(departments, "示例分公司", "", "总公司");
      for (int n = 1; n <= 54; n++) {
        append(departments, "业务部" + n, "", "示例分公司");
        append(departments, "项目组" + n, "", "业务部" + n);
      }

      Sheet people = employees.createSheet("员工");
      append(people, "姓名", "用户名", "分公司", "部门", "岗位", "电话号码");
      for (int n = 1; n <= 10000; n++) {
        String company = n <= 10 ? "总公司" : "示例分公司";
        int group = (n - 1) % 54 + 1;
        String department;
        String position;
        if (n <= 64) {
          department = n <= 10 ? "公司领导" : company;
          position = "负责人";
        } else if (n <= 170) {
          department = "业务部" + group;
          position = n <= 118 ? "部长" : "副部长";
        } else {
          department = "项目组" + group;
          position = n <= 224 ? "项目经理" : n <= 242 ? "项目副经理" : "员工";
        }
        String id = String.format(Locale.ROOT, "DEMO%06d", n);
        append(people, "演示员工" + n, id, company, department, position, "");
      }
      try (OutputStream org = Files.newOutputStream(target.resolve(WorkbookImportPlanner.ORGANIZATION_FILE));
          OutputStream staff = Files.newOutputStream(target.resolve(WorkbookImportPlanner.EMPLOYEE_FILE))) {
        organizations.write(org);
        employees.write(staff);
      }
    }
  }

  /** 全部字段按文本写入，保留工号前导零及空白列。 */
  private static void append(Sheet sheet, String... fields) {
    Row row = sheet.createRow(sheet.getPhysicalNumberOfRows());
    for (int i = 0; i < fields.length; i++) {
      row.createCell(i).setCellValue(fields[i]);
    }
  }
}
