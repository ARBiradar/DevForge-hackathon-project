import ast
import os
import re
import signal
import subprocess
import sys
import time
from pathlib import Path
from typing import List, Tuple
from app.schemas import MutationResponse, TestRunResponse


def run_pytest(repo_path: str, timeout_seconds: int = 300) -> TestRunResponse:
    root = Path(repo_path).resolve()
    start = time.monotonic()
    popen_kwargs = {}
    if os.name == "posix":
        popen_kwargs["start_new_session"] = True
    proc = subprocess.Popen(
        [sys.executable, "-m", "pytest", "-q"],
        cwd=str(root),
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        env={"PATH": "", "PYTHONPATH": str(root), "SYSTEMROOT": os.environ.get("SYSTEMROOT", "")},
        **popen_kwargs,
    )
    try:
        stdout, stderr = proc.communicate(timeout=timeout_seconds)
        duration_ms = int((time.monotonic() - start) * 1000)
        output = (stdout or "") + "\n" + (stderr or "")
        passed = 0
        failed = 0
        m_pass = re.search(r"(\d+)\s+passed", output)
        m_fail = re.search(r"(\d+)\s+(?:failed|error)", output)
        if m_pass:
            passed = int(m_pass.group(1))
        if m_fail:
            failed = int(m_fail.group(1))
        return TestRunResponse(
            passed_count=passed,
            failed_count=failed,
            exit_code=proc.returncode,
            duration_ms=duration_ms,
            output=output.strip(),
            success=proc.returncode == 0 and passed > 0,
        )
    except subprocess.TimeoutExpired:
        if os.name == "posix":
            try:
                os.killpg(os.getpgid(proc.pid), signal.SIGKILL)
            except ProcessLookupError:
                pass
        else:
            proc.kill()
        proc.communicate()
        return TestRunResponse(
            passed_count=0,
            failed_count=1,
            exit_code=124,
            duration_ms=timeout_seconds * 1000,
            output="Timeout expired while executing pytest",
            success=False,
        )


def _generate_mutants(source: str) -> List[Tuple[str, str]]:
    mutants: List[Tuple[str, str]] = []
    replacements = [
        (" + ", " - ", "ARITH_ADD_TO_SUB"),
        (" * ", " + ", "ARITH_MUL_TO_ADD"),
        (" <= ", " < ", "CMP_LE_TO_LT"),
        (" < ", " <= ", "CMP_LT_TO_LE"),
        (" == ", " != ", "CMP_EQ_TO_NE"),
        ("return True", "return False", "BOOL_TRUE_TO_FALSE"),
        ("return False", "return True", "BOOL_FALSE_TO_TRUE"),
    ]
    for old, new, label in replacements:
        if old in source:
            mutated = source.replace(old, new, 1)
            try:
                ast.parse(mutated)
                mutants.append((label, mutated))
            except SyntaxError:
                pass
    return mutants[:10]


def run_python_mutation(repo_path: str, target_files: List[str], timeout_seconds: int = 120) -> MutationResponse:
    root = Path(repo_path).resolve()
    total = 0
    killed = 0
    details = []
    for rel in target_files:
        path = (root / rel).resolve()
        if not path.is_relative_to(root) or not path.exists() or path.suffix != ".py":
            continue
        original = path.read_text(encoding="utf-8")
        try:
            for label, mutated in _generate_mutants(original):
                total += 1
                path.write_text(mutated, encoding="utf-8")
                res = run_pytest(str(root), timeout_seconds=min(timeout_seconds, 30))
                was_killed = res.exit_code != 0
                if was_killed:
                    killed += 1
                details.append({"file": rel, "operator": label, "killed": was_killed})
        finally:
            path.write_text(original, encoding="utf-8")
    survived = total - killed
    score = round((killed / total) * 100.0, 2) if total > 0 else 0.0
    return MutationResponse(
        total_mutants=total,
        killed_mutants=killed,
        survived_mutants=survived,
        mutation_score=score,
        details=details,
    )
