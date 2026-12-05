# Reasoning and coding benchmark

This small, offline benchmark makes repeated model comparisons reproducible.
It contains representative logic, mathematics, and programming tasks; it is
not an exhaustive measure of reasoning ability.

## Run a comparison

1. Give the model each `prompt` in `reasoning-smoke-v1.json` in a fresh
   conversation. Do not provide `answer-key-v1.json` to the model.
2. Repeat the full set three times per model. Keep the model name and run
   number consistent across all cases.
3. Save one JSON object per line in a local results file:

   ```json
   {"model":"local-model-name","run":1,"case_id":"logic-01","response":"Reasoning...\nVALID"}
   {"model":"local-model-name","run":1,"case_id":"proof-01","response":"Proof...","manual_score":3}
   ```

   For `exact` cases, the last non-empty response line is checked against the
   accepted answer-key values. For `manual` cases, review the complete response
   against the rubric and enter an integer `manual_score` from zero through
   `max_score`.
4. Score the file:

   ```text
   python scripts/score_benchmark.py --results benchmark-results.jsonl --report benchmark-report.json
   ```

The scorer uses only the Python standard library. It makes no network requests,
does not execute model-generated code, and omits raw responses from the report.
For programming cases, run code only in a separate disposable sandbox before
assigning a manual score. Record hardware, model quantization, inference
settings, latency, and output tokens separately; the score alone does not
measure speed or device performance.

Run the scorer's offline tests with:

```text
python -B -m unittest discover -s tests/benchmark -v
```

## Scoring

- Logic and short-answer mathematics are checked against accepted final-line
  answers. A correct answer without the requested explanation still receives
  the automatic point; explanation quality should be considered when
  interpreting results.
- The induction proof and programming solutions use a human rubric because
  textual proofs and generated source cannot be scored safely by exact-match
  comparison.
- Each model/run must include every case exactly once. Reports include
  per-category and overall points, so incomplete runs cannot appear as
  comparable scores.

The challenge prompts and answer key are bundled as Android assets under
`app/src/main/assets/benchmarks/`. The app sends only the prompt to the local
engine; it never includes expected answers or rubrics in the model request.
The offline scorer uses the same files, avoiding a second copy of the test set.
After each successful local-model load, GpTMax automatically runs the five
exact-answer smoke cases and shows the pass count in the Models screen. This
is a measurement only: it neither trains the model nor blocks its use.
Proof-writing and generated-code cases remain manual because the app does not
execute model-generated code as part of this check.
