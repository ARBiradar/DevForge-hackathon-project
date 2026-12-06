# DevForge — Prompt Catalog

All prompts are stored as versioned files under `orchestrator/src/main/resources/prompts/` and every LLM output records its `promptVersion` (`AI-001`).

| File | Version | Role (`AI-005`) | Isolation & Safety Rules |
| --- | --- | --- | --- |
| `task-generator-v1.md` | `task-generator-v1.0.0` | `TASK_GENERATOR` | Reads bounded `<UNTRUSTED_REPO_CONTENT>` snippets; strict JSON schema output; anti-injection framing (`SEC-007`). |
| `quality-rubric-v1.md` | `quality-rubric-v1.0.0` | `QUALITY_RUBRIC` | Scores clarity, repository relevance, and testability (`0.0..1.0`) (`AI-007`). |
| `solution-agent-v1.md` | `solution-agent-v1.0.0` | `SOLUTION_AGENT` | Runs in isolated per-task git workspace; forbidden from modifying pre-existing test files (`FR-024`); bounded self-repair (`FR-022`). |
| `test-generator-v1.md` | `test-generator-v1.0.0` | `TEST_GENERATOR` | Physically isolated `TestGenContext`: receives ONLY `TaskSpec` and pinned public signatures — zero solution patch access (`FR-032`). |
