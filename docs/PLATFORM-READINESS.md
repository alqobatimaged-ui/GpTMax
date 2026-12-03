# Multi-Platform Readiness Assessment — GpTMax

Date: 2026-12-03 · Baseline: `main` at the approval-gate fix commit · Evidence: local CI replay (Gradle 8.11.1 / AGP 8.10.1 / JDK 17 / SDK 36), repository audit, workflow review.

This document answers, with evidence, the standing question: **is the project ready to run, and are the Google Play / Apple / Android / Linux / Termux platform requirements met?** It is re-assessed on every release-candidate commit; claims are anchored to files and gates in this repository, not to intentions.

## 1. Verdict

| Platform | Verdict | One-line summary |
|---|---|---|
| Android 8.0+ (arm64, direct APK) | **READY (beta)** | CI builds a debug APK artifact on every push; R8 release gate; 141 JVM unit tests, two native test suites, and an on-emulator device gate. |
| Google Play | **TECHNICALLY READY — console operations pending** | targetSdk 36, INTERNET-only permissions, SHA-256 download integrity, privacy policy + Data Safety answers drafted. Blocking items are operational (signing, AAB upload, listing, testing tracks), not code. |
| Apple (iOS / macOS) | **NOT SUPPORTED** | No iOS/macOS codebase exists; the project is Android-native (Kotlin/Compose/JNI-NDK). Porting is a separate, unbudgeted project (§3). |
| Linux (desktop) | **CORE ONLY** | The native core and its tests compile with g++ on Linux (CI does exactly this); there is no desktop UI or packaged Linux application. |
| Termux | **CORE ONLY** | llama.cpp builds under Termux; the Android app itself cannot run inside Termux; no Termux build script is shipped yet. |

**"Is it ready to run?"** Yes — on Android 8.0+ arm64 hardware, today, via the CI-built APK. Play publication is gated only on Console-side operations (§2.3). Apple is not applicable to the current codebase; Linux/Termux are core-library ready but not product-ready.

## 2. Android and Google Play

### 2.1 Technical requirements (verified in-repo)

| Requirement | Status | Evidence |
|---|---|---|
| Target API level (Play requires API 36 for new apps/updates since Aug 31, 2026) | Met | `targetSdk = 36`, `compileSdk = 36` in `app/build.gradle.kts` |
| Minimum API declared | Met | `minSdk = 26` (Android 8.0) |
| Permission minimization | Met | Manifest declares only `INTERNET`; unused `POST_NOTIFICATIONS` removed; file access is a scoped SAF user grant |
| Backup/data exposure | Met | `allowBackup=false`; all user data is app-private |
| Model download integrity | Met | Streamed SHA-256 verified against the catalog before finalization (`DownloadIntegrity`, `ModelRepository`); corrupted artifacts deleted, never loaded |
| Release build hardening | Met | R8/minified `assembleRelease` is a required CI gate (unsigned artifact) |
| Sensitive files never committed | Met | CI repository-quality gate rejects key/model artifacts; `*.keystore` git-ignored |
| Privacy policy | Ready (hosting pending) | `landing/privacy-policy.html` — deploy to Vercel per `landing/README.md`, then set as the Play Console Privacy Policy URL |
| Data Safety form answers | Drafted | `docs/PLAY-RELEASE.md` §3 — no developer-side collection; user content transmitted only when the optional BYOK bridge is enabled, HTTPS-enforced |
| Unit + device test evidence | Met | 141 JVM unit tests (green locally on the exact CI toolchain after the gate regression fix); native Unicode + generation-budget suites; emulator device gate for sandbox guardrails |

### 2.2 Release build chain

- Signing: Play App Signing with a locally generated upload key (`docs/PLAY-RELEASE.md` §2); the release build stays unsigned in Gradle and is signed at upload time — no secrets in the repo.
- Versioning: `versionCode` bumped per upload; `versionName` moves off `0.1.0-alpha` when closed testing opens.

### 2.3 Remaining Play operations (outside the repo)

1. Deploy `landing/` and set the privacy-policy URL in Play Console.
2. Create the app in Play Console; enroll in Play App Signing; generate the upload keystore.
3. Upload a signed AAB to internal testing; run one real ARM64 device validation per `docs/m1-device-validation.md` and record metrics.
4. Complete Data Safety, content rating (expect Everyone / PEGI 3), target audience 13+, ads declaration.
5. Store assets: 512×512 icon, 1024×500 feature graphic, ≥2 phone screenshots.
6. Closed testing (note: new personal developer accounts require 20 testers for 14 days); then staged production rollout.
7. Store listing must acknowledge AI-generated features per current Play AI-content policy — the app ships a local model, so the declaration is straightforward.

## 3. Apple (iOS / macOS)

**Not supported, and honestly reported as such.** The repository contains no Swift/Objective-C/Xcode project, no iOS target, and no Kotlin Multiplatform wiring. The UI (Jetpack Compose Android), the storage layer (SAF/Room/DataStore), and the agent tool layer are Android-specific. What IS portable: llama.cpp itself (C++11, first-class iOS support) and the JNI bridge's core logic.

A credible iOS port would require one of:

- **Kotlin Multiplatform + Compose Multiplatform** — largest reuse of agent/context/router logic (pure-Kotlin modules already exist: classifier, parser, diff engine, journal semantics); the UI and storage layers would still need iOS replacements. Estimate: a multi-month, separately-funded project.
- **Native SwiftUI rewrite** reusing llama.cpp directly — cleanest end-user experience, highest cost.

Apple App Store adds its own gates (review guidelines 1.2/4.2 minimum functionality, on-device model size constraints, TestFlight pipeline). None of this is started; the platform remains a roadmap item, not a claim.

## 4. Linux (desktop)

What exists and is verified:

- The two native test suites (`tests/native/*.cpp`) compile with `-std=c++17 -Wall -Wextra -Werror` under g++ and run on Linux — the CI android job executes them on ubuntu-latest on every push.
- The vendored llama.cpp pin is Linux-first upstream; building it on Linux desktop is upstream-supported.

What does not exist: a desktop UI, a CLI runner, packaging (deb/AppImage/Flatpak), or a desktop agent loop. The Kotlin agent/context/router modules are JVM-pure where they avoid Android classes, so a future `gptmax-cli` (JVM + JNI llama.cpp) reusing ToolRegistry semantics is feasible, but it is unbuilt. Verdict: **core-library ready, product not ready.**

## 5. Termux

- llama.cpp compiles and runs under Termux (`pkg install clang cmake`, upstream-supported); the pinned llama.cpp inherits that.
- The GpTMax APK cannot run inside Termux (it is an Android application with SAF UI flows, not a shell program).
- No Termux build script is shipped. A reasonable future contribution: `scripts/build-termux.sh` that compiles the native core + a thin CLI against the same llama.cpp pin, mirroring the CI vendor step.

Verdict: **core feasible, product not shipped.**

## 6. Known honest limitations

- `gradle/wrapper/gradle-wrapper.jar` is not tracked in git (binary artifact; the CI installs Gradle directly via `gradle/actions/setup-gradle`). Fresh clones run `gradle wrapper --gradle-version 8.11.1` once or let Android Studio generate it.
- The CI device gate runs x86_64 emulator images; the ARM64 physical-device smoke runbook (`docs/m1-device-validation.md`) has not recorded a physical-device run with metrics yet.
- The device test matrix is small; no OEM-specific regression testing has been done.
- Release signing and store assets are operational items owned outside this repository (§2.3).

## 7. Ordered completion plan

1. Keep CI green from the approval-gate fix forward (android → release → device gates).
2. Deploy `landing/` to Vercel; verify `/` and `/privacy-policy`; set the Play Console Privacy Policy URL.
3. Play Console operations per §2.3 (signing → internal AAB → Data Safety → assets → closed testing → staged rollout).
4. Record a physical ARM64 device run from `docs/m1-device-validation.md` (checksum, context, RAM, latency, tokens/sec) and check the last open M1 roadmap item.
5. After first production exposure: optionally scope the iOS port (§3) and the Linux/Termux CLI runner (§4–5) as separate initiatives.
