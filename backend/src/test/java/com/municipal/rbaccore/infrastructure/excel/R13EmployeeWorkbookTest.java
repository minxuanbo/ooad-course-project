package com.municipal.rbaccore.infrastructure.excel;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Directory;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Option;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/** R13 核对批量新增员工模板中的可选部门、文件格式和人数上限。 */
class R13EmployeeWorkbookTest {
  private final EmployeeWorkbook files = new XlsxEmployeeWorkbook();
  private static final String PATH = "总公司 / 工程部（#7）";

  /** 下载后用真实工作簿填入信息，保留稀疏行号、前导零和可选空列。 */
  @Test
  @DisplayName("TC-R13 模板只列出本次部门，完整路径和文本编号往返一致")
  void R13_roundTrip() throws IOException {
    try (XSSFWorkbook book = open()) {
      assertTrue(book.isSheetHidden(1));
      assertEquals(PATH, book.getSheetAt(1).getRow(0).getCell(0).getStringCellValue());
      assertEquals(1, book.getSheetAt(1).getPhysicalNumberOfRows());
      assertEquals("C2:C501", book.getSheetAt(0).getDataValidations().getFirst()
          .getRegions().getCellRangeAddress(0).formatAsString());
      book.getSheetAt(0).createRow(1).createCell(0).setBlank();
      Row row = book.getSheetAt(0).createRow(5);
      row.createCell(0).setCellValue(" 001 ");
      row.createCell(1).setCellValue(" 示例 ");
      row.createCell(2).setCellValue(PATH);
      row.createCell(3).setCellValue("00123");
      assertEquals(List.of(new EmployeeWorkbook.Row(6, "001", "示例", PATH, "00123", "")),
          files.parse(save(book)));
    }
  }

  /** 目录只显示可选节点，缺失上级或循环引用都不能产生无限路径。 */
  @Test
  @DisplayName("TC-R13 部门路径区分同名节点，目录为空时不生成无效下拉框")
  void R13_visibleDepartmentsOnly() throws IOException {
    Directory directory = new Directory(List.of(
        new Option(1L, "总公司", null),
        new Option(7L, "工程部", 1L),
        new Option(8L, "工程部", 99L),
        new Option(9L, "项目组", 9L)));
    assertEquals(7L, directory.ids().get(PATH));
    assertEquals(8L, directory.ids().get("工程部（#8）"));
    assertEquals(9L, directory.ids().get("项目组（#9）"));
    try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(files.template(List.of())))) {
      assertTrue(book.getSheetAt(0).getDataValidations().isEmpty());
      assertEquals(0, book.getSheetAt(1).getPhysicalNumberOfRows());
      assertNull(book.getName("Departments"));
    }
  }

  /** 模板需在工作簿关闭成功后才能返回，失败时保留原始原因以便定位。 */
  @Test
  @DisplayName("TC-R13 工作簿关闭失败不得返回模板字节")
  void R13_templateCloseFailure() throws IOException {
    IOException failure = new IOException("close failed");
    try (XSSFWorkbook book = new XSSFWorkbook();
        MockedConstruction<XSSFWorkbook> ignored = mockConstruction(
            XSSFWorkbook.class, withSettings().defaultAnswer(delegatesTo(book)),
            (copy, context) -> doThrow(failure).when(copy).close())) {
      IllegalStateException error = assertThrows(IllegalStateException.class,
          () -> files.template(List.of(PATH)));
      assertEquals("无法生成员工导入模板", error.getMessage());
      assertSame(failure, error.getCause());
    }
  }

  /** 工号和手机号可以在本人行内相同，跨员工冲突另由服务核对。 */
  @Test
  @DisplayName("TC-R13 同行登录标识去重，工号姓名最多 100 字且部门必填")
  void R13_validatesRowFields() {
    String limit = "甲".repeat(100);
    EmployeeWorkbook.Row valid = new EmployeeWorkbook.Row(2, limit, limit, PATH, "", "");
    assertNull(valid.formatError());
    assertEquals(Set.of(limit), valid.identifiers());
    assertEquals(Set.of("001"), new EmployeeWorkbook.Row(3, "001", "甲", PATH, "001", "").identifiers());
    assertEquals("工号须填写 1 至 100 个字符",
        new EmployeeWorkbook.Row(4, " ", "甲", PATH, "", "").formatError());
    assertEquals("姓名须填写 1 至 100 个字符",
        new EmployeeWorkbook.Row(5, "002", limit + "乙", PATH, "", "").formatError());
    assertEquals("请从模板中选择所属部门",
        new EmployeeWorkbook.Row(6, "003", "丙", " ", "", "").formatError());
  }

  /** 表头缺失、无工作表和可启用宏的文件都不能当作普通模板。 */
  @Test
  @DisplayName("TC-R13 缺少文件、首行或工作表，以及含宏格式的工作簿均被拒绝")
  void R13_rejectsUnsupportedBooks() throws IOException {
    String size = "请上传不超过 2 MiB 的非空 Excel 文件。";
    rejected(null, size);
    rejected(new byte[0], size);
    String macro = "请使用下载的无宏员工导入模板。";
    try (XSSFWorkbook book = new XSSFWorkbook(XSSFWorkbookType.XLSM)) {
      book.createSheet();
      rejected(save(book), macro);
    }
    try (XSSFWorkbook book = new XSSFWorkbook()) {
      rejected(save(book), macro);
      book.createSheet().createRow(1).createCell(0).setCellValue("001");
      rejected(save(book), "表头不正确，请按模板保留工号、姓名、所属部门、手机号码和岗位。");
    }
  }

  /** 使用同一组压缩条目区分容器超限、压缩数据截断和缺少工作簿结构。 */
  @Test
  @DisplayName("TC-R13 区分 128 个条目和 16 MiB 解压上限，截断或非工作簿返回对应提示")
  void R13_checksArchiveLimits() throws IOException {
    byte[] atLimit = archive(128, 0);
    rejected(atLimit, "无法读取工作簿，请使用下载的 .xlsx 模板。");
    rejected(archive(129, 0), "工作簿内容过多，请使用空白模板重新填写。");
    rejected(archive(128, 1), "工作簿解压后过大，请分批导入。");
    rejected(Arrays.copyOf(atLimit, 64), "工作簿已损坏，请重新下载模板并填写。");
  }

  /** 分块写入 16 MiB 的空数据，不在堆上保留完整的展开内容。 */
  private byte[] archive(int entries, int extraBytes) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      byte[] block = new byte[8192];
      for (int i = 0; i < entries; i++) {
        zip.putNextEntry(new ZipEntry("part" + i));
        if (i == 0) {
          for (int j = 0; j < 2048; j++) {
            zip.write(block);
          }
          zip.write(block, 0, extraBytes);
        }
        zip.closeEntry();
      }
    }
    return bytes.toByteArray();
  }

  /** 验证压缩边界和工作簿格式错误不会被笼统的异常翻译掩盖。 */
  private void rejected(byte[] content, String expected) {
    BusinessException error = assertThrows(BusinessException.class, () -> files.parse(content));
    assertEquals("INVALID_ARGUMENT", error.getCode());
    assertEquals(expected, error.getMessage());
  }

  /** 不解释公式或外来列，错误文件不能被当成空白员工批次。 */
  @Test
  @DisplayName("TC-R13 拒绝空表、破损文件、篡改表头、公式和额外列")
  void R13_rejectMalformed() throws IOException {
    assertThrows(BusinessException.class, () -> files.parse(new byte[] {1, 2}));
    assertThrows(BusinessException.class, () -> files.parse(new byte[2097153]));
    try (XSSFWorkbook book = open()) {
      assertThrows(BusinessException.class, () -> files.parse(save(book)));
      Row row = book.getSheetAt(0).createRow(1);
      row.createCell(0).setCellFormula("1+2");
      assertThrows(BusinessException.class, () -> files.parse(save(book)));
      row.getCell(0).removeFormula();
      row.getCell(0).setCellValue("007");
      row.createCell(5).setCellValue("角色");
      assertThrows(BusinessException.class, () -> files.parse(save(book)));
      row.removeCell(row.getCell(5));
      book.getSheetAt(0).getRow(0).getCell(2).setCellValue("角色");
      assertThrows(BusinessException.class, () -> files.parse(save(book)));
    }
  }

  /** 一次导入允许填写全部 500 行，禁止静默截断第 501 名员工。 */
  @Test
  @DisplayName("TC-R13 正好 500 行可读取，多一行整批拒绝")
  void R13_sizeBoundary() throws IOException {
    try (XSSFWorkbook book = open()) {
      for (int index = 1; index <= 500; index++) {
        book.getSheetAt(0).createRow(index).createCell(0).setCellValue(index);
      }
      assertEquals(500, files.parse(save(book)).size());
      book.getSheetAt(0).createRow(501).createCell(0).setCellValue("超量");
      assertThrows(BusinessException.class, () -> files.parse(save(book)));
    }
  }

  /** 以实际提供给用户的模板作为输入。 */
  private XSSFWorkbook open() throws IOException {
    return new XSSFWorkbook(new ByteArrayInputStream(files.template(List.of(PATH))));
  }

  /** 将内存修改写入完整的 XLSX 文件。 */
  private byte[] save(XSSFWorkbook book) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    book.write(bytes);
    return bytes.toByteArray();
  }
}
