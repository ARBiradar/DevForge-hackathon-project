from typing import List, Optional, Dict, Any
from pydantic import BaseModel, Field

WORKER_SCHEMA_VERSION = "worker.v1"


class DetectRequest(BaseModel):
    repo_path: str


class DetectResponse(BaseModel):
    schema_version: str = WORKER_SCHEMA_VERSION
    language: str
    framework: Optional[str] = None
    build_tool: str
    runtime_version: str
    test_framework: str
    dependencies: List[str] = Field(default_factory=list)


class AnalyzeRequest(BaseModel):
    repo_path: str


class CodeUnit(BaseModel):
    file_path: str
    module_name: str
    classes: List[str] = Field(default_factory=list)
    functions: List[str] = Field(default_factory=list)
    imports: List[str] = Field(default_factory=list)
    line_count: int = 0


class AnalyzeResponse(BaseModel):
    schema_version: str = WORKER_SCHEMA_VERSION
    total_python_files: int
    parsed_files: int
    coverage_ratio: float
    total_lines: int
    units: List[CodeUnit] = Field(default_factory=list)


class TestRunRequest(BaseModel):
    repo_path: str
    command: Optional[str] = None
    timeout_seconds: int = 300


class TestRunResponse(BaseModel):
    schema_version: str = WORKER_SCHEMA_VERSION
    passed_count: int
    failed_count: int
    exit_code: int
    duration_ms: int
    output: str
    success: bool


class TaskTextItem(BaseModel):
    task_id: str
    text: str
    affected_files: List[str] = Field(default_factory=list)


class SimilarityRequest(BaseModel):
    tasks: List[TaskTextItem]
    threshold: float = 0.80


class SimilarityPair(BaseModel):
    task_a_id: str
    task_b_id: str
    cosine_score: float
    structural_score: float
    combined_score: float
    is_duplicate: bool


class SimilarityResponse(BaseModel):
    schema_version: str = WORKER_SCHEMA_VERSION
    pairs: List[SimilarityPair] = Field(default_factory=list)


class MutationRequest(BaseModel):
    repo_path: str
    target_files: List[str] = Field(default_factory=list)
    timeout_seconds: int = 120


class MutationResponse(BaseModel):
    schema_version: str = WORKER_SCHEMA_VERSION
    total_mutants: int
    killed_mutants: int
    survived_mutants: int
    mutation_score: float
    details: List[Dict[str, Any]] = Field(default_factory=list)
