import hmac
import os
from fastapi import Depends, FastAPI, Header, HTTPException
from pathlib import Path
from app.analyzer import analyze_python_repo, detect_python_repo
from app.sandbox_adapter import run_pytest, run_python_mutation
from app.schemas import (
    AnalyzeRequest,
    AnalyzeResponse,
    DetectRequest,
    DetectResponse,
    MutationRequest,
    MutationResponse,
    SimilarityRequest,
    SimilarityResponse,
    TestRunRequest,
    TestRunResponse,
    WORKER_SCHEMA_VERSION,
)
from app.similarity import compute_similarity_matrix

app = FastAPI(title="DevForge Python Worker", version="1.0.0")


def verify_worker_auth(x_devforge_worker_token: str | None = Header(default=None)) -> None:
    expected = (os.environ.get("DEVFORGE_WORKER_SECRET") or os.environ.get("DEVFORGE_WORKER_TOKEN") or "").strip()
    if not expected:
        return
    if not x_devforge_worker_token or not hmac.compare_digest(x_devforge_worker_token, expected):
        raise HTTPException(status_code=401, detail="Unauthorized worker call")


def _validate_path(repo_path: str) -> str:
    p = Path(repo_path).resolve()
    allowed_root = os.environ.get("DEVFORGE_WORKSPACES_ROOT", "").strip()
    if allowed_root:
        root = Path(allowed_root).resolve()
        if p == root or not p.is_relative_to(root):
            raise HTTPException(status_code=403, detail="Repository path outside approved workspace root")
    if not p.exists() or not p.is_dir():
        raise HTTPException(status_code=400, detail=f"Repository path not found: {repo_path}")
    return str(p)


@app.get("/health")
def health():
    return {"status": "UP", "schema_version": WORKER_SCHEMA_VERSION}


@app.post("/worker/v1/detect", response_model=DetectResponse, dependencies=[Depends(verify_worker_auth)])
def detect(req: DetectRequest):
    return detect_python_repo(_validate_path(req.repo_path))


@app.post("/worker/v1/analyze", response_model=AnalyzeResponse, dependencies=[Depends(verify_worker_auth)])
def analyze(req: AnalyzeRequest):
    return analyze_python_repo(_validate_path(req.repo_path))


@app.post("/worker/v1/test", response_model=TestRunResponse, dependencies=[Depends(verify_worker_auth)])
def test_repo(req: TestRunRequest):
    return run_pytest(_validate_path(req.repo_path), timeout_seconds=req.timeout_seconds)


@app.post("/worker/v1/similarity", response_model=SimilarityResponse, dependencies=[Depends(verify_worker_auth)])
def similarity(req: SimilarityRequest):
    return compute_similarity_matrix(req.tasks, req.threshold)


@app.post("/worker/v1/mutate", response_model=MutationResponse, dependencies=[Depends(verify_worker_auth)])
def mutate(req: MutationRequest):
    return run_python_mutation(_validate_path(req.repo_path), req.target_files, req.timeout_seconds)
