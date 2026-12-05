# GpTMax — Model Selection (on-device GGUF + BYOK cloud)

## On-device catalog (Q4_K_M, llama.cpp)

| Entry | Model | Size | Min RAM | Role |
|---|---|---|---|---|
| `qwen25-coder-0.5b` | Qwen2.5-Coder-0.5B-Instruct | ≈0.4 GB | 1 GB | Instant chat, autocomplete |
| `qwen25-coder-1.5b` | Qwen2.5-Coder-1.5B-Instruct | ≈1.1 GB | 2 GB | Light local coder |
| `qwen25-coder-3b`   | Qwen2.5-Coder-3B-Instruct   | ≈1.9 GB | 4 GB | **Default local coder** |
| `qwen25-coder-7b`   | Qwen2.5-Coder-7B-Instruct   | ≈4.7 GB | 8 GB | Flagship devices |
| `smollm2-1.7b`      | SmolLM2-1.7B-Instruct       | ≈1.1 GB | 2 GB | Ultra-light assistant |

Facts verified from the Qwen2.5-Coder release (Nov 2024):

- The family ships six sizes: 0.5B / 1.5B / 3B / 7B / 14B / 32B — Apache 2.0.
- **Qwen2.5-Coder-32B-Instruct** is the SOTA open code model of its release:
  it matches GPT-4o on EvalPlus / LiveCodeBench / BigCodeBench, scores
  **73.7 on Aider (code repair)** and 65.9 on McEval across 40+ languages.
- Everything ≥0.5B uses the ChatML template — already implemented in
  `LocalEngine.ChatML`.

## MiniCPM5 family (OpenBMB) — eval benchmark default + coding flagship

Verified 2026-12-04 from the official OpenBMB model cards (`openbmb/MiniCPM5-2B`,
`openbmb/MiniCPM5-15B-A2.5B-Q4_K_M-LCO-GGUF`); both **Apache-2.0** (no commercial
registration needed, unlike the older MiniCPM-2B). Both are wired into the
`ModelCatalog` with exact LFS byte sizes + SHA-256 download verification.

| Entry | Arch | GGUF (Q4_K_M) | Min RAM | SWE-bench V. | SWE-bench Pro | LiveCodeBench v6 |
|---|---|---|---|---|---|---|
| `minicpm5-2b` | dense 2B | 1.45 GiB | 2 GB | 46.4 | 14.4 | 69.1 |
| `minicpm5-15b-a25b` | MoE 15B / **2.5B active** | 8.55 GiB | 12 GB | **68.4** | **52.2** | — |

Additional verified 15B-A2.5B scores: **Terminal-Bench 50.2**, **Claw-Gym 73.2**
(agent tasks). Per-token compute is 2.5B-class (2B-class energy), knowledge is
15B-class. OpenBMB documents harness compatibility with Codex / Claude Code /
DeepSeek Harness — i.e. real tool-calling and multi-step file operations, which
is exactly GpTMax's agent loop shape.

Role split (project-owner directive, 2026-12-04):

- **MiniCPM5-2B** = the default agent-eval benchmark model (Phase C rows in
  `eval/RESULTS.md`) and the light coder for any phone — it is the model whose
  `format_ok_rate` / `task_success_rate` numbers decide whether the agent loop
  ships.
- **MiniCPM5-15B-A2.5B** = the coding flagship for 12 GB+ RAM devices.
  Official desktop guidance for the Q4_K_M build is 16 GB; on Android it is
  gated to `minRamGb = 12`.

Engine compatibility (verified from upstream commit history):

- Dense MiniCPM5: tokenizer support landed 2026-05-27, chat parser 2026-06-28 —
  supported by any recent llama.cpp.
- **MoE** MiniCPM5-15B-A2.5B: support landed 2026-11-29
  (`e18d1b21`, "models : add MiniCPM5 MoE support (#32644)") — this is why the
  vendor pin was bumped from `1fb8a26` (2026-11-22) to `e18d1b21` on the same
  day the entries were added; the MoE GGUF cannot load on the older pin.

Size correction: widely-quoted "6.8 GB" figures for the 15B GGUF do not match
the official `Q4_K_M-LCO` artifact, which is 9,186,770,944 bytes (8.55 GiB /
9.19 GB). The catalog stores the exact LFS byte count and its SHA-256.

## Cloud tier (BYOK, OpenAI-compatible)

| Provider | Base URL | Model id | Role |
|---|---|---|---|
| GLM Coding Plan | `https://open.bigmodel.cn/api/paas/v4` | `glm-4.6` | Plan/validate brain |
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` | Cheap long-context |
| OpenRouter | `https://openrouter.ai/api/v1` | `anthropic/claude-sonnet-4` | Frontier quality |
| Ollama on PC (LAN) | `http://<pc-ip>:11434/v1` | `qwen2.5-coder:7b` | Free heavy tier |

## Agentic scale — on a PC, not the phone

**Qwen3-Coder-30B-A3B-Instruct** (verified specs): MoE with **30.5B total /
3.3B active** parameters, 128 experts (8 active), native **256K context**
(YaRN-extendable to 1M), agentic function-calling format, non-thinking mode.
Run it behind the Ollama preset — GpTMax phones just route to it.

## Compressed quantization — the LookAtMyQuant path (Phase 5)

Verified from `github.com/ShinMegamiBoson/lookatmyquant` (MIT, 625★):

> "A quantization compiler that delivers **12× lower KL than Q4_K_M at the
> same file size**."

- It is a **quantization compiler**: it measures per-block KL damage against
  a calibration set, allocates bits by Fisher information, and emits recipes
  (Trellis codes) compiled to **GGUF files that run in llama.cpp unmodified**.
- This is exactly GpTMax's Phase 5 "quantization lab": compile the default
  coder at **half-size with near-standard quality** (e.g. a ≈1.0 GB 3B-class
  coder), then measure against Q4_K_M at equal size before shipping.
- License note: the compiler is MIT; the base model's license still governs
  redistribution of each GGUF.

## Adding a model

1. Put the GGUF in `files/models/` (via Models tab download or adb push).
2. Tap **Load** — after a successful load, the app runs the local reasoning
   smoke check and shows its score in the Models screen.
3. Tune context/threads in Settings if the device struggles.

The smoke check is read-only and local: it sends five short challenge prompts
to the loaded model, compares their final lines with the bundled answer key,
and does not update model weights or prevent using a lower-scoring model.
Proof and coding cases are available in `benchmarks/README.md` for manual
evaluation; the app does not execute generated code during the automatic check.
