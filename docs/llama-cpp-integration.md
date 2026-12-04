# llama.cpp Android integration

> **Pin source of truth:** `app/src/main/cpp/VENDOR.md`. CI enforces pin
> consistency (`scripts/ci/check_vendor_pin.py`, repository-quality workflow).
> This page was written at the M0 integration and originally documented the
> first pin (`f4f6f2e7db76e98c95cc9b7fc608ea669c806044`); it has been
> re-aligned to the current verified pin below. The CVE posture of the current
> pin is documented in Issue #2.

## Pinned upstream source

- Repository: https://github.com/ggml-org/llama.cpp
- Revision: `1fb8a269603b497fc1ce7dab2f2fc5c1be7a51cb`
  ("opencl: add coopmat GEMM for Adreno 850 (#32686)", master, 2026-11-22)
- Revision URL: https://github.com/ggml-org/llama.cpp/commit/1fb8a269603b497fc1ce7dab2f2fc5c1be7a51cb
- Upstream license: MIT (`LICENSE` at the pinned revision).
- Fetch method: pinned-commit tarball materialized into
  `app/src/main/cpp/llama.cpp` (git-ignored by design — deliberately **not** a
  submodule) by every Gradle job in `.github/workflows/android-build.yml`;
  the local equivalent is documented in `VENDOR.md`.

The pin is intentionally explicit and must not be replaced with a moving branch or tag. Updates require reviewing the upstream diff, license, Android/NDK compatibility, and the public C API before changing the SHA, followed by a rebuild and a `nativeIsLoaded()` smoke test (see `VENDOR.md`).

## Android build configuration

GpTMax builds the upstream `llama` library as a static dependency and links it into `gptmax_native`. The Android build disables tools, examples, server, subprocess support, OpenSSL, optional desktop/GPU backends, and runtime backend loading (`LLAMA_BUILD_*` OFF). The CPU backend uses the portable ARMv8-A baseline; architecture-specific runtime tuning is deferred until device capability detection is implemented. `nGpuLayers=0` today — Vulkan/OpenCL backends are deferred and must be measurement-driven.

## Native contract (current)

The JNI bridge is written against the API surface catalogued in
`app/src/main/cpp/VENDOR.md` (model load/free, vocab, context, tokenize,
decode, sampler chain, EOG detection, token→piece). Implementation notes live
in `docs/m1-implementation.md`; streaming inference with cooperative stop is
provided by the `bridge/` layer. Keep `VENDOR.md` authoritative for API-level
details and the upgrade procedure.

## Historical note — M0 contract snapshot

At the first integration commit the contract was load/unload/shutdown only
(`nativeLoadModel(path)` with a bounded 2048-token context,
`nativeUnloadModel()`, `nativeShutdown()`, JNI state behind a mutex) and did
**not** yet provide tokenization, prompt evaluation, sampling, token
streaming, cancellation, model metadata UI, or a device-level inference proof.
Those landed in M1 and later phases. GGUF weights are still never stored in
this repository: downloads are SHA-256-verified against the catalog before
reaching the engine (`data/repo/ModelRepository.kt`), and the SAF flow copies
selected files into app-private storage before any filesystem path reaches
JNI.
