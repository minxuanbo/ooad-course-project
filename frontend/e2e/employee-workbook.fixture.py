"""将虚构员工写入本机隔离验收库返回的模板，保留隐藏部门表和下拉选项。"""
from pathlib import Path
import sys
from xml.etree import ElementTree as ET
from zipfile import ZIP_DEFLATED, ZipFile

NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
SHEET = "xl/worksheets/sheet1.xml"


def fill_template(template: Path, target: Path, username: str) -> None:
    """读取下载模板内工程部的实际选项，通过文本单元格保留工号前导零。"""
    with ZipFile(template) as source, ZipFile(target, "w", ZIP_DEFLATED) as result:
        strings = ET.fromstring(source.read("xl/sharedStrings.xml"))
        department = next(cell.text for cell in strings.iter(NS + "t")
                          if cell.text and cell.text.endswith("工程部（#2）"))
        sheet = ET.fromstring(source.read(SHEET))
        if sheet.find(".//" + NS + "dataValidation") is None:
            raise ValueError("模板缺少所属部门下拉选项")
        row = ET.SubElement(sheet.find(NS + "sheetData"), NS + "row", r="2")
        for column, value in zip("ABCDE", (username, "批量导入验收", department, "", "文员")):
            cell = ET.SubElement(row, NS + "c", r=column + "2", t="inlineStr")
            ET.SubElement(ET.SubElement(cell, NS + "is"), NS + "t").text = value
        for name in source.namelist():
            result.writestr(name, ET.tostring(sheet, encoding="utf-8") if name == SHEET else source.read(name))


if __name__ == "__main__":
    fill_template(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
