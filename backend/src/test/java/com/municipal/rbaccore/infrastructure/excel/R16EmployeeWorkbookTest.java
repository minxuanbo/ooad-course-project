package com.municipal.rbaccore.infrastructure.excel;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证模板下拉来源、文件格式与导入边界，不在这里重复测试人员授权。 */
class R16EmployeeWorkbookTest {
  private final EmployeeWorkbook files = new XlsxEmployeeWorkbook();
  private static final String PATH = "总公司 / 工程部（#7）";

  /** 下载后用真实工作簿填入信息，保留稀疏行号、前导零和可选空列。 */
  @Test
  @DisplayName("TC-R16 模板只列出本次部门，完整路径和文本编号往返一致")
  void R16_roundTrip() throws IOException {
    try (XSSFWorkbook book = open()) {
      assertTrue(book.isSheetHidden(1));
      assertEquals(PATH, book.getSheetAt(1).getRow(0).getCell(0).getStringCellValue());
      assertEquals(1, book.getSheetAt(1).getPhysicalNumberOfRows());
      assertEquals("C2:C501", book.getSheetAt(0).getDataValidations().getFirst()
          .getRegions().getCellRangeAddress(0).formatAsString());
      Row row = book.getSheetAt(0).createRow(5);
      row.createCell(0).setCellValue(" 001 ");
      row.createCell(1).setCellValue(" 示例 ");
      row.createCell(2).setCellValue(PATH);
      row.createCell(3).setCellValue("00123");
      assertEquals(List.of(new EmployeeWorkbook.Row(6, "001", "示例", PATH, "00123", "")),
          files.parse(save(book)));
    }
  }

  /** 不解释公式或外来列，错误文件不能被当成空白员工批次。 */
  @Test
  @DisplayName("TC-R16 拒绝空表、破损文件、篡改表头、公式和额外列")
  void R16_rejectMalformed() throws IOException {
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
  @DisplayName("TC-R16 正好 500 行可读取，多一行整批拒绝")
  void R16_sizeBoundary() throws IOException {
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
