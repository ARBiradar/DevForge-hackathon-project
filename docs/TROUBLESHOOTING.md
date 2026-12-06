# DevForge — Troubleshooting Guide

| Symptom | Root Cause | Resolution |
| --- | --- | --- |
| `401 Unauthorized` on `/api/v1/*` | Missing or expired Bearer JWT (`SEC-008`). | Call `POST /api/v1/auth/login` and attach `Authorization: Bearer <token>`. |
| `Repository rejected by pom.xml security policy` | Untrusted build plugin (`exec-maven-plugin`, `gmavenplus-plugin`) or unsupported JDK (`SEC-015`, `SEC-016`). | Remove disallowed build plugins and use JDK 17 or 21. |
| `Publish blocked by FR-045 validation gate` | Task did not pass baseline-fail, reference-pass, regression-pass, or determinism checks. | Inspect `/api/v1/tasks/{id}` validation reports and rejection reason. |
| `Python worker unavailable` | `python-worker` service stopped or unreachable. | Java pipelines continue normally (`ARC-002`); start `python-worker` via `docker compose up -d python-worker` for Python repos. |
| `Mockito self-attach warning / hang on JDK 21+` | Dynamic agent attach restricted by JVM. | Pass `-javaagent:<path-to-byte-buddy-agent.jar>` in `argLine` (automatically handled by `SandboxService` when present). |
| `Zip-slip path traversal detected` | Uploaded ZIP contains `..` or absolute paths. | Repackage archive with clean relative paths only. |
