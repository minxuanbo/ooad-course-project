package com.municipal.rbaccore.infrastructure.excel;

import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/** 员工表格适配器。模板内的部门列表只用于辅助选择，写入时由服务重新查库核对。 */
@Component
public class XlsxEmployeeWorkbook implements EmployeeWorkbook {
  private static final List<String> HEADERS = List.of("工号", "姓名", "所属部门", "手机号码", "岗位");
  private static final int ROW_LIMIT = 500;
  private static final int FILE_LIMIT = 2 * 1024 * 1024;
  private static final String DIRECTORY = "部门目录";

  /** 使用文本列保留前导零，固定首行，选择列表引用隐藏表的命名区域。 */
  @Override
  public byte[] template(List<String> departments) {
    try (XSSFWorkbook book = new XSSFWorkbook()) {
      Sheet sheet = book.createSheet("员工导入");
      sheet.createFreezePane(0, 1);
      CellStyle text = book.createCellStyle();
      text.setDataFormat(book.createDataFormat().getFormat("@"));
      CellStyle header = book.createCellStyle();
      Font font = book.createFont();
      font.setBold(true);
      font.setColor(IndexedColors.WHITE.getIndex());
      header.setFont(font);
      header.setFillForegroundColor(IndexedColors.ROYAL_BLUE.getIndex());
      header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      org.apache.poi.ss.usermodel.Row titles = sheet.createRow(0);
      titles.setHeightInPoints(24);
      for (int index = 0; index < HEADERS.size(); index++) {
        sheet.setDefaultColumnStyle(index, text);
        sheet.setColumnWidth(index, (index == 2 ? 56 : 22) * 256);
        Cell cell = titles.createCell(index);
        cell.setCellValue(HEADERS.get(index));
        cell.setCellStyle(header);
      }
      addDepartmentChoices(book, sheet, departments);
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      book.write(output);
      return output.toByteArray();
    } catch (IOException failure) {
      throw new IllegalStateException("无法生成员工导入模板", failure);
    }
  }

  /** 引用单元格区域以支持较长的部门清单，路径本身按文本写入。 */
  private void addDepartmentChoices(XSSFWorkbook book, Sheet sheet, List<String> departments) {
    Sheet directory = book.createSheet(DIRECTORY);
    book.setSheetHidden(1, true);
    if (departments.isEmpty()) return;
    for (int index = 0; index < departments.size(); index++) {
      directory.createRow(index).createCell(0).setCellValue(departments.get(index));
    }
    Name range = book.createName();
    range.setNameName("Departments");
    range.setRefersToFormula("'" + DIRECTORY + "'!$A$1:$A$" + departments.size());
    DataValidationHelper helper = sheet.getDataValidationHelper();
    DataValidation list = helper.createValidation(
        helper.createFormulaListConstraint(range.getNameName()),
        new CellRangeAddressList(1, ROW_LIMIT, 2, 2));
    list.setShowErrorBox(true);
    list.createErrorBox("部门无效", "请从下拉列表选择部门。部门有变化时请重新下载模板。");
    sheet.addValidationData(list);
  }

  /** 只读员工页，拒绝宏、公式和与模板不符的数据，保留 Excel 中的原始行号。 */
  @Override
  public List<Row> parse(byte[] content) {
    if (content == null || content.length == 0 || content.length > FILE_LIMIT) {
      throw BusinessException.bad("请上传不超过 2 MiB 的非空 Excel 文件。");
    }
    checkArchive(content);
    try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(content))) {
      if (book.isMacroEnabled() || book.getNumberOfSheets() == 0) {
        throw BusinessException.bad("请使用下载的无宏员工导入模板。");
      }
      Sheet sheet = book.getSheetAt(0);
      if (!HEADERS.equals(values(sheet.getRow(0)))) {
        throw BusinessException.bad("表头不正确，请按模板保留工号、姓名、所属部门、手机号码和岗位。");
      }
      List<Row> rows = new ArrayList<>();
      for (org.apache.poi.ss.usermodel.Row input : sheet) {
        if (input.getRowNum() == 0) continue;
        List<String> cells = values(input);
        if (cells.stream().allMatch(String::isBlank)) continue;
        if (input.getRowNum() > ROW_LIMIT) {
          throw BusinessException.bad("请将员工信息填写在第 2 至 501 行，每次最多导入 500 人。");
        }
        rows.add(new Row(input.getRowNum() + 1, cells.get(0), cells.get(1), cells.get(2),
            cells.get(3), cells.get(4)));
      }
      if (rows.isEmpty()) throw BusinessException.bad("请至少填写一名员工。");
      return List.copyOf(rows);
    } catch (BusinessException failure) {
      throw failure;
    } catch (IOException | RuntimeException failure) {
      throw BusinessException.bad("无法读取工作簿，请使用下载的 .xlsx 模板。");
    }
  }

  /** 在 POI 构建工作簿对象前限制解压总量及文件个数，避免更改进程全局配置。 */
  private void checkArchive(byte[] content) {
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
      int remaining = 16 * 1024 * 1024;
      int count = 0;
      byte[] buffer = new byte[8192];
      while (zip.getNextEntry() != null) {
        if (++count > 128) throw BusinessException.bad("工作簿内容过多，请使用空白模板重新填写。");
        int size;
        while ((size = zip.read(buffer)) != -1) {
          remaining -= size;
          if (remaining < 0) throw BusinessException.bad("工作簿解压后过大，请分批导入。");
        }
      }
      if (count == 0) throw BusinessException.bad("请上传 .xlsx 格式的 Excel 文件。");
    } catch (IOException | IllegalArgumentException failure) {
      throw BusinessException.bad("工作簿已损坏，请重新下载模板并填写。");
    }
  }

  /** 跳过未填写的单元格，不接受公式缓存值和额外列。 */
  private List<String> values(org.apache.poi.ss.usermodel.Row input) {
    if (input == null) return List.of();
    String[] values = {"", "", "", "", ""};
    for (Cell cell : input) {
      String value = switch (cell.getCellType()) {
        case BLANK -> "";
        case STRING -> cell.getStringCellValue().strip();
        case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
        default -> throw BusinessException.bad("单元格 " + cell.getAddress() + " 请填写文本，不支持公式或错误值。");
      };
      if (value.isEmpty()) continue;
      if (cell.getColumnIndex() >= values.length) {
        throw BusinessException.bad("第 " + (input.getRowNum() + 1) + " 行含有模板之外的数据。");
      }
      values[cell.getColumnIndex()] = value;
    }
    return List.of(values);
  }
}
