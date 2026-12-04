# Multi-Platform Readiness Assessment — GpTMax

Date: 2026-12-03 · Baseline: `main` at 9e6f9f6 (world-class repo polish) · Evidence: live CI runs on all five dependency PRs (2026-12-03 08:03–08:15 UTC), local CI replay (Gradle 8.11.1 / AGP 8.10.1 / JDK 17 / SDK 36), repository audit, workflow review.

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
| Privacy policy | Authored; hosting pending one push | `landing/privacy-policy.html` is on `main`; the auto-deploy workflow (`.github/workflows/deploy-landing.yml`, GitHub Pages) plus the relative-link fix are queued in the pending push of the landing commit — Pages needs no account or token, and `https://tibatechapp-ship-it.github.io/GpTMax/privacy-policy.html` becomes the Play Console URL (Vercel stays the custom-domain alternative; the connected Vercel account currently has no teams/projects, so Pages is the operative path) |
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
- Publishing is access-blocked, not content-blocked: the GitHub App write scope for this repository was revoked mid-session (403 on integration writes) and no token is stored in the environment, so the landing commit (Pages auto-deploy workflow) and this evidence update sit queued on local `main` awaiting a restored authorization. The readiness verdict itself does not depend on that push: every claim above is anchored to content already on `origin/main` at 9e6f9f6 or to CI runs already recorded on GitHub.

## 7. Ordered completion plan

1. ✅ CI verified live, not just replayed: on 2026-12-03 all five Dependabot PRs ran the full gate chain — the room-2.8.5 branch passed assemble/lint/unit-test, the R8 release gate AND the on-emulator device gate; the Kotlin/KSP/AGP/serialization major bumps correctly failed the assemble gate. Keep CI green from the approval-gate fix forward.
2. Publish `landing/` (GitHub Pages via the queued landing commit), verify `/` and `/privacy-policy`, then set the Play Console Privacy Policy URL.
3. Play Console operations per §2.3 (signing → internal AAB → Data Safety → assets → closed testing → staged rollout).
4. Record a physical ARM64 device run from `docs/m1-device-validation.md` (checksum, context, RAM, latency, tokens/sec) and check the last open M1 roadmap item.
5. After first production exposure: optionally scope the iOS port (§3) and the Linux/Termux CLI runner (§4–5) as separate initiatives.

## 8. Dependency update triage (Dependabot PRs #3–#7, opened 2026-12-03)

Per `DEPENDENCY_POLICY.md` rule 7 (upgrade deliberately, record test results), each PR is triaged by its live CI run:

| PR | Bump | CI verdict | Decision |
|---|---|---|---|
| #5 | room 2.6.1 → 2.8.5 | **All gates green** (unit + R8 release + emulator device) | Merge on first write access — CI-evidenced compatibility |
| #3 | KSP 2.1.0-1.0.29 → 2.3.14 | Assemble gate red | Keep open / close; needs the matched Kotlin+KSP toolchain move done deliberately |
| #4 | AGP 8.10.1 → 9.5.3 | Assemble gate red | Keep open / close; major AGP upgrade is its own verified initiative |
| #6 | kotlinx-serialization 1.7.3 → 1.13.0 | Assemble gate red | Keep open / close; re-evaluate together with the Kotlin bump |
| #7 | Kotlin 2.1.0 → 2.4.21 | Assemble gate red | Keep open / close; requires KSP + Compose compiler alignment in one deliberate PR |
