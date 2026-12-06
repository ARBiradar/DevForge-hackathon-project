import ast
import os
from pathlib import Path
from typing import List
from app.schemas import AnalyzeResponse, CodeUnit, DetectResponse


def _iter_python_files(root: Path) -> List[Path]:
    real_root = root.resolve()
    files: List[Path] = []
    for dirpath, dirnames, filenames in os.walk(real_root, followlinks=False):
        dirnames[:] = [
            d for d in dirnames
            if d not in {".git", "__pycache__", ".venv", "venv", ".pytest_cache"}
            and not (Path(dirpath) / d).is_symlink()
        ]
        for name in filenames:
            if name.endswith(".py"):
                candidate = Path(dirpath) / name
                if candidate.is_symlink():
                    continue
                try:
                    if candidate.resolve().is_relative_to(real_root):
                        files.append(candidate)
                except OSError:
                    continue
    return sorted(files)


def detect_python_repo(repo_path: str) -> DetectResponse:
    root = Path(repo_path).resolve()
    deps: List[str] = []
    framework = None
    pyproject = root / "pyproject.toml"
    reqs = root / "requirements.txt"
    if reqs.exists():
        for line in reqs.read_text(encoding="utf-8", errors="ignore").splitlines():
            clean = line.strip()
            if clean and not clean.startswith("#"):
                deps.append(clean.split("==")[0].split(">=")[0].strip())
    if pyproject.exists():
        text = pyproject.read_text(encoding="utf-8", errors="ignore").lower()
        for fw in ("fastapi", "django", "flask"):
            if fw in text:
                framework = fw
                break
    for d in deps:
        if d.lower() in {"fastapi", "django", "flask"}:
            framework = d.lower()
            break
    return DetectResponse(
        language="python",
        framework=framework,
        build_tool="pip/pytest",
        runtime_version="3.12",
        test_framework="pytest",
        dependencies=deps,
    )


def analyze_python_repo(repo_path: str) -> AnalyzeResponse:
    root = Path(repo_path).resolve()
    py_files = _iter_python_files(root)
    units: List[CodeUnit] = []
    parsed = 0
    total_lines = 0

    for file_path in py_files:
        rel = file_path.relative_to(root).as_posix()
        content = file_path.read_text(encoding="utf-8", errors="ignore")
        lines = len(content.splitlines())
        total_lines += lines
        try:
            tree = ast.parse(content, filename=rel)
            parsed += 1
        except SyntaxError:
            continue
        classes = [node.name for node in ast.walk(tree) if isinstance(node, ast.ClassDef)]
        functions = [
            node.name
            for node in ast.walk(tree)
            if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))
        ]
        imports: List[str] = []
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                imports.extend(alias.name for alias in node.names)
            elif isinstance(node, ast.ImportFrom) and node.module:
                imports.append(node.module)
        units.append(
            CodeUnit(
                file_path=rel,
                module_name=rel.removesuffix(".py").replace("/", "."),
                classes=classes,
                functions=functions,
                imports=sorted(set(imports)),
                line_count=lines,
            )
        )

    ratio = round(parsed / len(py_files), 4) if py_files else 0.0
    return AnalyzeResponse(
        total_python_files=len(py_files),
        parsed_files=parsed,
        coverage_ratio=ratio,
        total_lines=total_lines,
        units=units,
    )
