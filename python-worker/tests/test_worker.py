from pathlib import Path
from fastapi.testclient import TestClient
from app.main import app

client = TestClient(app)
PY_FIXTURE = str((Path(__file__).resolve().parents[2] / "fixtures" / "reference-repos" / "py-calc-service").resolve())


def test_health_returns_schema_version():
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["schema_version"] == "worker.v1"


def test_detect_and_analyze_python_fixture():
    det = client.post("/worker/v1/detect", json={"repo_path": PY_FIXTURE})
    assert det.status_code == 200
    assert det.json()["language"] == "python"
    assert det.json()["test_framework"] == "pytest"

    ana = client.post("/worker/v1/analyze", json={"repo_path": PY_FIXTURE})
    assert ana.status_code == 200
    body = ana.json()
    assert body["total_python_files"] >= 2
    assert body["coverage_ratio"] == 1.0


def test_run_pytest_on_fixture():
    resp = client.post("/worker/v1/test", json={"repo_path": PY_FIXTURE})
    assert resp.status_code == 200
    data = resp.json()
    assert data["success"] is True
    assert data["passed_count"] == 5
    assert data["failed_count"] == 0


def test_similarity_detects_duplicates_and_distinct():
    resp = client.post(
        "/worker/v1/similarity",
        json={
            "threshold": 0.75,
            "tasks": [
                {"task_id": "T1", "text": "add discount code support to checkout order", "affected_files": ["a.py", "b.py"]},
                {"task_id": "T2", "text": "add discount code support to checkout order", "affected_files": ["a.py", "b.py"]},
                {"task_id": "T3", "text": "implement csv inventory export endpoint", "affected_files": ["c.py"]},
            ],
        },
    )
    assert resp.status_code == 200
    pairs = resp.json()["pairs"]
    assert pairs[0]["is_duplicate"] is True
    assert pairs[1]["is_duplicate"] is False


def test_mutation_runs_on_python_fixture():
    resp = client.post(
        "/worker/v1/mutate",
        json={"repo_path": PY_FIXTURE, "target_files": ["billing/calculator.py"]},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["total_mutants"] >= 1
    assert data["mutation_score"] >= 50.0


def test_invalid_repo_path_returns_400():
    resp = client.post("/worker/v1/detect", json={"repo_path": "/does/not/exist/12345"})
    assert resp.status_code == 400


def test_mutation_blocks_sibling_prefix_traversal():
    resp = client.post(
        "/worker/v1/mutate",
        json={"repo_path": PY_FIXTURE, "target_files": ["../py-calc-service-evil/calc.py"]},
    )
    assert resp.status_code == 200
    assert resp.json()["total_mutants"] == 0


def test_worker_auth_enforced_when_secret_configured(monkeypatch):
    monkeypatch.setenv("DEVFORGE_WORKER_SECRET", "unit-test-worker-secret")
    health = client.get("/health")
    assert health.status_code == 200

    unauth = client.post("/worker/v1/detect", json={"repo_path": PY_FIXTURE})
    assert unauth.status_code == 401

    wrong = client.post(
        "/worker/v1/detect",
        json={"repo_path": PY_FIXTURE},
        headers={"X-DevForge-Worker-Token": "wrong-token"},
    )
    assert wrong.status_code == 401

    ok = client.post(
        "/worker/v1/detect",
        json={"repo_path": PY_FIXTURE},
        headers={"X-DevForge-Worker-Token": "unit-test-worker-secret"},
    )
    assert ok.status_code == 200

