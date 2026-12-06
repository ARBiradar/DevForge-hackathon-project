# DevForge — Regulatory, Standards & License Compliance Matrix

**Last Updated:** 2026-11-29  
**Scope:** Self-hosted / single-tenant MVP operating on public open-source repositories with admin/author accounts (no payment card data, no PHI/healthcare data, no public consumer sign-up).

---

| Regulation / Standard | Applicability & Reason | Relevant Obligation | Technical Control in DevForge | Status | Evidence & Review Notes |
| --- | --- | --- | --- | --- | --- |
| **OWASP ASVS 5.0.0** (Architecture, Auth, Validation, Sandboxing) | Applicable technical security baseline (Master Prompt Section 3 & 7). | V2 Auth, V4 Access Control, V5 Input Validation, V12 Files, V13 API. | Spring Security JWT (`SEC-008`), BCrypt, canonical path checks (`SEC-009`), DTO bean validation, hardened Docker sandbox (`SEC-001`..`SEC-005`). | Implemented | Verified by `SecurityControllerTest`, `ZipSlipTest`, `MaliciousRepoSecurityTest`. |
| **Open-Source License Compliance** (`SEC-011`) | Applicable: DevForge ingests public OSS repositories and redistributes derived challenge packages/patches. | Respect upstream license terms; flag copyleft (GPL/AGPL) or unknown licenses before redistribution. | `LicenseDetector` inspects `LICENSE*` and `pom.xml`/`pyproject.toml`, records SPDX identifier, sets `licenseWarning=true` for copyleft/unknown licenses, surfaces badge in API & Dashboard. | Implemented | Verified by `LicenseDetectorTest` & repo detail UI. Legal review required before commercial redistribution of non-permissive repo challenges. |
| **EU GDPR / India DPDP Act 2023** | Limited scope in MVP: stores only admin/author usernames & audit actors (no end-user PII or public user registration, `ASSUMPTION-7`). | Data minimization, purpose limitation, access control, deletion capability. | Minimal user schema (`username`, BCrypt hash, `role`), authenticated access, 30-day sandbox log retention metadata, cascading repo/artifact deletion (`DELETE /api/v1/repositories/{id}`). | Implemented (MVP scope) | Full DPIA & retention automation review required before V1 multi-tenant SaaS launch. |
| **WCAG 2.2 AA** (`NFR-013`) | Could in MVP / Required in V1 for Web UI accessibility. | Semantic HTML, keyboard navigation, color contrast, accessible labels. | Semantic landmarks, ARIA labels on controls/status badges, keyboard-focusable navigation & filter controls in React UI. | Partial (MVP baseline) | Formal axe-core / screen-reader audit scheduled for V1 (`NFR-013`). |
| **Third-Party Dependency Licenses** (`A7.6`, Section 20) | Applicable: all platform dependencies must permit commercial use. | Avoid GPL/AGPL transitive dependencies in platform code. | Dependencies restricted to Apache-2.0 / MIT / BSD / EPL-2.0 libraries (Spring Boot, Spring AI, JavaParser Apache-2.0, JGit EDL-1.0, React/Vite MIT, FastAPI MIT). | Implemented | Maven/npm license review documented; `mvn` / `npm` BOM check in CI. |
| **PCI DSS / HIPAA** | **Not Applicable** in MVP. | Cardholder / PHI safeguards. | Platform processes zero payment cards (`Section 5.2`) and zero healthcare records. | N/A | Re-evaluate only if V1 introduces billing. |

> **Human Review Gate:** Legal counsel must review upstream repository licenses before publishing challenges derived from copyleft (`GPL`/`AGPL`/`LGPL`) or `UNKNOWN` repositories (`licenseWarning=true`).
