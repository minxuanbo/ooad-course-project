"""核对需求、用例、覆盖说明和同编号测试文件之间的引用。"""

from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
SUITES = (
    "backend/src/test/java", "frontend/tests", "frontend/render-tests",
    "frontend/e2e", "backend/scripts/tests", "scripts/tests",
)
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


def verify():
    """区分需求行的主要入口、覆盖说明中的补充源码和跨需求引用。"""
    rows = sections(DOCS / "requirements.md", r"^\| R(\d{2}) \|")
    coverage = sections(DOCS / "requirements/coverage.md", r"^### R(\d{2}) · ")
    errors = []
    if set(rows) != {f"{i:02}" for i in range(1, len(rows) + 1)} or not rows:
        errors.append("需求编号应从 R01 连续排列")
    if rows.keys() != coverage.keys():
        errors.append(f"覆盖说明编号差异 {sorted(rows.keys() ^ coverage.keys())}")
    linked = set()
    for number, row in rows.items():
        key = f"R{number}"
        case, source = row.splitlines()[0].split("|")[2:4]
        cases = LINK.findall(case)
        if len(cases) != 1 or not cases[0].endswith("-cases.md"):
            errors.append(f"{key} 应关联一份完整用例文档")
        else:
            path = DOCS / cases[0]
            if not path.is_file() or f"TC-{key}" not in path.read_text(encoding="utf-8"):
                errors.append(f"{key} 未找到同编号用例")
        direct = LINK.findall(source)
        if not any(TEST_NAME.match(Path(link).name) for link in direct):
            errors.append(f"{key} 缺少编号测试入口")
        for link in direct:
            match = TEST_NAME.match(Path(link).name)
            if "#" in link or (match and match[1] != number):
                errors.append(f"{key} 应指向同编号的完整文件 {link}")
            if not (DOCS / link).is_file():
                errors.append(f"{key} 文件不存在 {link}")
            linked.add((number, (DOCS / link).resolve()))
        notes = coverage.get(number, "")
        if f"TC-{key}" not in notes:
            errors.append(f"{key} 缺少覆盖说明")
        for link in LINK.findall(notes):
            if "://" not in link:
                path = (DOCS / "requirements" / link.split("#")[0]).resolve()
                if not path.is_file():
                    errors.append(f"{key} 覆盖说明引用失效 {link}")
                linked.add((number, path))

    count = 0
    for suite in SUITES:
        for path in (ROOT / suite).rglob("*"):
            match = TEST_NAME.match(path.name)
            if not match or path.suffix not in {".java", ".mjs", ".ts", ".py"}:
                continue
            count += 1
            if (match[1], path) not in linked:
                errors.append(f"没有同编号引用 {path.relative_to(ROOT)}")
            text = path.read_text(encoding="utf-8")
            tags = set(re.findall(r"TC-R(\d{2})(?!\d)", text))
            if path.suffix == ".py" and not tags:
                # 既有 unittest 按模块和类使用 Rxx，夹具内可能引用其他编号的数据。
                if f"R{match[1]}" not in text:
                    errors.append(f"脚本缺少编号 {path.name}")
            elif tags != {match[1]}:
                errors.append(f"{path.name} 场景编号不匹配 {sorted(tags)}")
    print(f"需求 {len(rows)} 条，编号测试文件 {count} 份，引用问题 {len(errors)} 项")
    return errors


if __name__ == "__main__":
    issues = verify()
    for issue in issues:
        print(issue, file=sys.stderr)
    sys.exit(bool(issues))
