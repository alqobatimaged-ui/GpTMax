# Changelog

All notable changes to GpTMax are documented in this file. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versioning follows [SemVer](https://semver.org/). Until the first stable release, entries accumulate under `[Unreleased]`; published artifacts carry the alpha suffix in `versionName`.

## [Unreleased]

### Added

- 2026-12-04 — Agent evaluation benchmark spec (`docs/AGENT-EVAL.md`): 30 fixed fixture tasks in four categories (READ / SEARCH / EXACT EDIT / WORKFLOW), metrics with a hard ≥ 90% tool-call format gate, GBNF grammar-constrained decoding plan with a with/without measurement protocol, an adversarial guard suite (injection→.env, approval bypass, path escape, sandbox escape), and a four-phase harness plan (JVM replay → scripted loop → on-device → CI).
- 2026-12-04 — Vendor-pin consistency gate: `scripts/ci/check_vendor_pin.py` fails CI when the llama.cpp pin documented in `app/src/main/cpp/VENDOR.md` drifts from the `LLAMA_PIN` vendored by the build workflow. Issue #2 (CVE-2026-43622 / CVE-2026-70639) resolved with upstream evidence: the referenced fix commit landed 2025-12-17, the vendored pin is 2026-11-22 (postdates the fix, past b7446), `new_1batch`/`bench_1model` are absent from the vendored tree, and examples/tests/server are not compiled (`LLAMA_BUILD_*` OFF).
- 2026-12-03 — Central fail-closed capability gate (Phase 7): one classifier maps every tool to READ / WRITE / PROCESS / NETWORK / PUBLISH / CREDENTIAL / MERGE / UNKNOWN; freshly parsed plans and resume snapshots both re-derive gating from it; network/publish/credential/merge and UNKNOWN tools can never be auto-approved.
- 2026-12-03 — SHA-256-verified model downloads: streamed hashing, constant-time comparison against the catalog (HuggingFace LFS oids) before a download is finalized; corrupted or tampered artifacts are deleted and reported, never exposed to the engine. targetSdk/compileSdk raised to 36 (Android 16) with AGP 8.10.1 / Gradle 8.11.1.
- 2026-11-25 — Google Play readiness pass: permission minimization (INTERNET-only), bilingual landing site with a full privacy policy (the Play Console Privacy Policy URL), and a release checklist with exact Data Safety form answers.
- 2026-11-25 — Honest agent outcomes (Phase 5): DONE is earned — failed, rejected, truncated or inconclusive runs land in PARTIAL / BLOCKED / VERIFY_FAILED with the distinction visible in the UI; patch_file with unified-diff preview; real-diff review evidence with explicit uncertainty.
- 2026-11-25 — Durable data layer (Phase 6): full-copy rollback journal with meta-last commit points and index rebuild on boot; journal-verified resume (skip-applied / surface-drift detection); TOCTOU re-read immediately before every mutation; auto-approve never covers command execution.
- 2026-11-25 — Command sandbox (Phase 4): process isolation, scratch-dir confinement, bare environment, wall-clock timeout with destroyForcibly, output caps, policy denials — validated on-device by an emulator gate.
- 2026-11-25 — Inference safety gates and resumable runs persisted across process death (Phases 2–3): atomically written snapshots, valid-JSON arg capping, workspace-pinned resume.
- 2026-11-25 — Data-protection lockdown of the tool layer and verified-save UI wiring (Phase 1).
- 2026-11-25 — Initial local-first AI coding studio: Compose UI (ar/en, RTL), llama.cpp JNI engine (arm64), GGUF catalog with progress downloads, BYOK cloud bridge (OpenAI-compatible SSE), agent loop with human approval gate, Room/DataStore persistence, SAF-scoped workspace.

### Fixed

- 2026-12-03 — Approval-gate regression introduced by the Phase 7 refactor: parsed write steps silently skipped the approval gate because the gate predicate was derived from `!autoApproveMayCover()` (WRITE is auto-approvable, so the negation un-gated write_file / patch_file / delete_file). The gate is now derived from the capability class (everything except pure READ is gated, fail-closed) and resume snapshots re-derive the same rule, so an old snapshot cannot carry an un-gated mutation past the gate. Reproduced locally (5 failing unit tests), fixed; 141 unit tests and lintDebug green on Gradle 8.11.1 / AGP 8.10.1 / SDK 36.
- 2026-11-25 — Emulator device-gate fix for symlinked app-data paths (canonicalize the root before the cwd assertion).
