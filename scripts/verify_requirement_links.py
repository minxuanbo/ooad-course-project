"""核对需求、用例、覆盖说明和同编号测试文件之间的引用。"""

from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
FUNCTIONAL_JAVA = "functional/backend/src/test/java"
FUNCTIONAL_SUITES = (FUNCTIONAL_JAVA, "functional/tests")
MAIN_SUITES = (
    "backend/src/test/java", "frontend/tests", "frontend/render-tests",
    "frontend/e2e", "backend/scripts/tests", "scripts/tests",
)
SUITES = FUNCTIONAL_SUITES + MAIN_SUITES
LAST_REQUIREMENT = 41
TEST_NAME = re.compile(r"(?:test_)?[rR](\d{2})(?!\d)")
LINK = re.compile(r"\]\(([^)]+)\)")


def sections(path, start):
    """按编号切分正文，发现重复编号时保留原始文件名。"""
    text = path.read_text(encoding="utf-8")
    parts = re.split(start, text, flags=re.MULTILINE)
    result = {}
    for number, content in zip(parts[1::2], parts[2::2]):
        if number in result:
            raise ValueError(f"{path.name} 重复 R{number}")
        result[number] = content
    return result


def verify_java(path, text, key, errors):
    """检查本项目 JUnit 测试声明和两种 DisplayName 写法，不统计夹具方法。"""
    if not re.search(rf"\bclass\s+{path.stem}\b", text) or not path.name.endswith("Test.java"):
        errors.append(f"{path.name} 类名须与文件名一致并以 Test 结尾")
    if re.fullmatch(r"r\d+", path.parent.name):
        if path.parent.name != key.lower():
            errors.append(f"{path.name} 与需求目录不符")
        if not re.search(rf"(?m)^package [\w.]+\.{key.lower()};$", text):
            errors.append(f"{path.name} 包声明须以 {key.lower()} 结尾")
    declarations = re.findall(
        r"(?m)^((?:  @[^\n]*\n|    [^\n]*\n|  \}\)\n)+)  (?:public )?void (\w+)\(",
        text,
    )
    count = 0
    annotation = r"(?m)^\s*@(Test|TestFactory|ParameterizedTest|RepeatedTest)\b"
    for attributes, name in declarations:
        if not re.search(annotation, attributes):
            continue
        count += 1
        number = rf"{key}(?!\d)"
        if not re.search(number, name) or not re.search(rf'DisplayName\("TC-{number}', attributes):
            errors.append(f"{path.name} 的 {name} 需要同编号方法名和显示名")
    if not count or count != len(re.findall(annotation, text)):
        errors.append(f"{path.name} 有未识别的测试声明，请核对注解和方法")
    return count


def verify_attribution(path, text, key, errors):
    """检查 Java、前端和脚本注释开头的需求归属，允许正文引用其他需求。"""
    prefix = r"""(?m)^[ \t]*(?:/\*+|//|\*+|#|["']{3})[ \t]*(R\d{2})(?!\d)"""
    for tag in re.findall(prefix, text):
        if tag != key:
            errors.append(f"{path.name} 注释标为 {tag}，应为 {key}")


def verify_case_ids(key, notes, errors):
    """合并同一业务的多个场景时，表格首列的用例编号仍须唯一。"""
    seen = set()
    for tag in re.findall(r"(?m)^\|\s*(TC-R\d{2}-[A-Z]+)\b", notes):
        if not tag.startswith(f"TC-{key}-"):
            errors.append(f"{key} 用例表中出现其他需求的编号 {tag}")
        if tag in seen:
            errors.append(f"{key} 用例表重复使用编号 {tag}")
        seen.add(tag)


def verify_functional(rows, errors):
    """核对共用验收和复用测试，按独立需求收集函数式专项测试。"""
    primary = set()
    roots = [ROOT / suite for suite in FUNCTIONAL_SUITES]
    directory = ROOT / "functional/docs"
    local = sections(directory / "requirements.md", r"^### R(\d{2}) ")
    if list(local) != list(rows):
        errors.append("独立工程与主工程的需求编号或顺序不同")
    for number, section in local.items():
        key = f"函数式 R{number}"
        main = rows.get(number, "").split("\n## ", 1)[0]
        body = section.split("\n## ", 1)[0]
        if main.partition("\n")[0] != body.partition("\n")[0]:
            errors.append(f"{key} 标题不一致")
        for label in ("操作", "验收", "边界"):
            pattern = rf"(?m)^\*\*{label}\*\*[ \t　]+(.+)$"
            values = re.findall(pattern, body)
            if len(values) != 1 or not values[0].strip():
                errors.append(f"{key} 需要一条{label}说明")
            elif number not in {"38", "41"} and values != re.findall(pattern, main):
                errors.append(f"{key} 的共用{label}说明与主工程不同")
        links = LINK.findall(body)
        cases = "../../docs/backend-test-cases.md"
        if links.count(cases) != 1 or len(links) != len(set(links)):
            errors.append(f"{key} 应引用整份用例，且不能重复链接")
        shared = {(DOCS / item).resolve() for item in LINK.findall(main)}
        dedicated = set()
        reused = set()
        for link in links:
            if link == cases:
                continue
            file = (directory / link).resolve()
            match = TEST_NAME.match(file.name)
            if not match or match[1] != number or not file.is_file() or "#" in link:
                errors.append(f"{key} 测试源码归属有误 {link}")
            elif any(file.is_relative_to(root) for root in roots):
                dedicated.add(file)
            elif file in shared:
                reused.add(file)
            else:
                errors.append(f"{key} 共用测试源码归属有误 {link}")
        # 课程首次建档仅复用接入脚本，其余需求保留独立工程的同编号 Java 测试。
        if number == "31" and not reused:
            errors.append(f"{key} 缺少共用的课程接入测试")
        if number != "31" and not any(
                file.is_relative_to(ROOT / FUNCTIONAL_JAVA) and file.parent.name == f"r{number}"
                and re.fullmatch(rf"R{number}[A-Za-z0-9_]*Test\.java", file.name)
                for file in dedicated):
            errors.append(f"{key} 缺少同编号专项测试")
        primary.update((number, file) for file in dedicated)
    return primary


def verify():
    """区分需求行的主要入口、覆盖说明中的补充源码和跨需求引用。"""
    rows = sections(DOCS / "requirements.md", r"^### R(\d{2}) ")
    coverage = sections(DOCS / "backend-test-cases.md", r"^### R(\d{2}) · ")
    errors = []
    expected = [f"{i:02}" for i in range(1, LAST_REQUIREMENT + 1)]
    if list(rows) != expected:
        errors.append(f"需求应从 R01 到 R{LAST_REQUIREMENT:02} 按自然数连续排列")
    if rows.keys() != coverage.keys():
        errors.append(f"覆盖说明编号差异 {sorted(rows.keys() ^ coverage.keys())}")
    elif list(rows) != list(coverage):
        errors.append("需求与测试用例的排列顺序不一致")
    functional = verify_functional(rows, errors)
    linked = set()
    primary = set()
    for number, row in rows.items():
        key = f"R{number}"
        body = row.split("\n## ", 1)[0]
        if number in coverage and body.partition("\n")[0] != coverage[number].partition("\n")[0]:
            errors.append(f"{key} 需求和测试用例标题不同")
        for label in ("操作", "验收", "边界"):
            if not re.search(rf"(?m)^\*\*{label}\*\*[ \t　]+\S", body):
                errors.append(f"{key} 缺少{label}说明")
        targets = LINK.findall(body)
        if targets.count("backend-test-cases.md") != 1:
            errors.append(f"{key} 应关联整份测试用例文档")
        direct = [link for link in targets if link != "backend-test-cases.md"]
        if len(direct) != len(set(direct)):
            errors.append(f"{key} 需求行重复引用同一源码")
        if not any(TEST_NAME.match(Path(link).name) and
                   any(link.startswith(f"../{suite}/") for suite in MAIN_SUITES) for link in direct):
            errors.append(f"{key} 缺少编号测试入口")
        for link in direct:
            match = TEST_NAME.match(Path(link).name)
            if "#" in link or (match and match[1] != number):
                errors.append(f"{key} 应指向同编号的完整文件 {link}")
            path = (DOCS / link).resolve()
            if path.is_relative_to(ROOT / "functional"):
                errors.append(f"{key} 函数式测试应列在独立工程的需求文档中 {link}")
            elif not path.is_file():
                errors.append(f"{key} 文件不存在 {link}")
            else:
                primary.add((number, path))
        notes = coverage.get(number, "").split("\n## ", 1)[0]
        verify_case_ids(key, notes, errors)
        if f"TC-{key}" not in notes:
            errors.append(f"{key} 缺少覆盖说明")
        # 不同场景可指向同一文件，同一条场景内不能重复列出它。
        for line in notes.splitlines():
            targets = LINK.findall(line)
            if len(targets) != len(set(targets)):
                errors.append(f"{key} 同一场景重复引用")
        for link in LINK.findall(notes):
            if "://" not in link and not link.startswith("#"):
                path = (DOCS / link.split("#")[0]).resolve()
                if not path.is_file():
                    errors.append(f"{key} 覆盖说明引用失效 {link}")
                linked.add((number, path))

    count = 0
    methods = 0
    for suite in SUITES:
        for path in (ROOT / suite).rglob("*"):
            if path.suffix not in {".java", ".mjs", ".ts", ".py"}:
                continue
            match = TEST_NAME.match(path.name)
            if not match:
                if path.name.endswith(("Test.java", "Tests.java", ".spec.mjs", ".test.mjs")) or (
                        path.suffix == ".py" and path.name.startswith("test_")):
                    errors.append(f"测试文件缺少需求编号 {path.relative_to(ROOT)}")
                continue
            count += 1
            if suite in FUNCTIONAL_SUITES:
                if (match[1], path) not in functional:
                    errors.append(f"独立需求未直接引用函数式测试 {path.relative_to(ROOT)}")
            elif (match[1], path) not in linked and (match[1], path) not in primary:
                errors.append(f"没有同编号引用 {path.relative_to(ROOT)}")
            text = path.read_text(encoding="utf-8")
            verify_attribution(path, text, "R" + match[1], errors)
            if path.suffix == ".java":
                methods += verify_java(path, text, "R" + match[1], errors)
            tags = set(re.findall(r"TC-R(\d{2})(?!\d)", text))
            if path.suffix == ".py" and not tags:
                # 既有 unittest 按模块和类使用 Rxx，夹具内可能引用其他编号的数据。
                if f"R{match[1]}" not in text:
                    errors.append(f"脚本缺少编号 {path.name}")
            elif tags != {match[1]}:
                errors.append(f"{path.name} 场景编号不匹配 {sorted(tags)}")
    print(f"需求 {len(rows)} 条，编号测试文件 {count} 份，Java 方法 {methods} 个，引用问题 {len(errors)} 项")
    return errors


if __name__ == "__main__":
    issues = verify()
    for issue in issues:
        print(issue, file=sys.stderr)
    sys.exit(bool(issues))
