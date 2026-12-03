#!/usr/bin/env python3
"""Score saved model responses for the offline reasoning benchmark."""

from __future__ import annotations

import argparse
import json
import sys
from collections import defaultdict
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app" / "src" / "main" / "assets" / "benchmarks"
CHALLENGE_FILE = ASSETS / "reasoning-smoke-v1.json"
ANSWER_KEY_FILE = ASSETS / "answer-key-v1.json"


def load_json(path: Path) -> dict[str, Any]:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ValueError(f"cannot read {path}: {exc}") from exc
    if not isinstance(value, dict):
        raise ValueError(f"{path} must contain a JSON object")
    return value


def load_benchmark() -> tuple[dict[str, Any], dict[str, Any]]:
    challenge = load_json(CHALLENGE_FILE)
    answer_key = load_json(ANSWER_KEY_FILE)
    if challenge.get("benchmark_id") != answer_key.get("benchmark_id"):
        raise ValueError("challenge and answer-key benchmark_id values do not match")

    cases = challenge.get("cases")
    keyed_cases = answer_key.get("cases")
    if not isinstance(cases, list) or not isinstance(keyed_cases, dict):
        raise ValueError("benchmark cases or answer-key cases have an invalid shape")

    ids = [case.get("id") for case in cases if isinstance(case, dict)]
    if (
        len(ids) != len(cases)
        or any(not isinstance(case_id, str) or not case_id for case_id in ids)
        or len(set(ids)) != len(ids)
    ):
        raise ValueError("challenge case ids must be present and unique")
    if set(ids) != set(keyed_cases):
        raise ValueError("challenge and answer-key case ids do not match")

    for case in cases:
        if case.get("scoring") not in {"exact", "manual"}:
            raise ValueError(f"unknown scoring mode for {case['id']}")
        if type(case.get("max_score")) is not int or case["max_score"] <= 0:
            raise ValueError(f"invalid max_score for {case['id']}")
        if not isinstance(case.get("category"), str) or not case["category"].strip():
            raise ValueError(f"invalid category for {case['id']}")
        if not isinstance(case.get("prompt"), str) or not case["prompt"].strip():
            raise ValueError(f"missing prompt for {case['id']}")
        key = keyed_cases[case["id"]]
        if case["scoring"] == "exact":
            accepted = key.get("accepted_final_lines")
            if (
                not isinstance(accepted, list)
                or not accepted
                or any(not isinstance(value, str) or not value.strip() for value in accepted)
            ):
                raise ValueError(f"missing accepted_final_lines for {case['id']}")
        else:
            rubric = key.get("rubric")
            if not isinstance(rubric, list) or not rubric or any(
                not isinstance(item, str) or not item.strip() for item in rubric
            ):
                raise ValueError(f"missing rubric for {case['id']}")

    return challenge, answer_key


def read_results(path: Path) -> list[dict[str, Any]]:
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError as exc:
        raise ValueError(f"cannot read results file {path}: {exc}") from exc

    records: list[dict[str, Any]] = []
    for line_number, line in enumerate(lines, start=1):
        if not line.strip():
            continue
        try:
            record = json.loads(line)
        except json.JSONDecodeError as exc:
            raise ValueError(f"invalid JSON on line {line_number}: {exc}") from exc
        if not isinstance(record, dict):
            raise ValueError(f"line {line_number} must contain a JSON object")
        records.append(record)
    return records


def normalize_final_line(response: str) -> str:
    lines = [line.strip() for line in response.splitlines() if line.strip()]
    if not lines:
        return ""
    return lines[-1].strip("`*_ \t\r\n.。!！?？:：").casefold()


def score_records(
    records: list[dict[str, Any]],
    challenge: dict[str, Any],
    answer_key: dict[str, Any],
) -> dict[str, Any]:
    if not records:
        raise ValueError("results contain no records")

    cases = {case["id"]: case for case in challenge["cases"]}
    keys = answer_key["cases"]
    grouped: dict[tuple[str, int], dict[str, dict[str, Any]]] = defaultdict(dict)

    for index, record in enumerate(records, start=1):
        model = record.get("model")
        run = record.get("run")
        case_id = record.get("case_id")
        response = record.get("response")
        if not isinstance(model, str) or not model.strip():
            raise ValueError(f"record {index}: model must be a non-empty string")
        if type(run) is not int or run < 1:
            raise ValueError(f"record {index}: run must be a positive integer")
        if not isinstance(case_id, str) or case_id not in cases:
            raise ValueError(f"record {index}: unknown case_id {case_id!r}")
        if not isinstance(response, str) or not response.strip():
            raise ValueError(f"record {index}: response must be a non-empty string")

        group = grouped[(model.strip(), run)]
        if case_id in group:
            raise ValueError(f"duplicate result for model={model!r}, run={run}, case={case_id}")
        case = cases[case_id]
        score = record.get("manual_score")
        if case["scoring"] == "exact":
            if score is not None:
                raise ValueError(f"record {index}: exact-scored case must not have manual_score")
            answer = normalize_final_line(response)
            accepted = {
                normalize_final_line(value)
                for value in keys[case_id]["accepted_final_lines"]
            }
            points = case["max_score"] if answer in accepted else 0
        else:
            if type(score) is not int or not 0 <= score <= case["max_score"]:
                raise ValueError(
                    f"record {index}: manual_score must be an integer from 0 to {case['max_score']}"
                )
            points = score

        group[case_id] = {"category": case["category"], "score": points}

    expected_ids = set(cases)
    scored_models: dict[str, list[dict[str, Any]]] = defaultdict(list)
    for (model, run), results in sorted(grouped.items()):
        actual_ids = set(results)
        if actual_ids != expected_ids:
            missing = sorted(expected_ids - actual_ids)
            extra = sorted(actual_ids - expected_ids)
            raise ValueError(
                f"incomplete run for model={model!r}, run={run}; "
                f"missing={missing}, extra={extra}"
            )

        categories: dict[str, dict[str, int]] = defaultdict(lambda: {"score": 0, "max_score": 0})
        total = 0
        max_total = 0
        for case_id, result in results.items():
            maximum = cases[case_id]["max_score"]
            category = categories[result["category"]]
            category["score"] += result["score"]
            category["max_score"] += maximum
            total += result["score"]
            max_total += maximum

        scored_models[model].append(
            {
                "run": run,
                "score": total,
                "max_score": max_total,
                "percent": round(100 * total / max_total, 1),
                "categories": {
                    name: {
                        **values,
                        "percent": round(100 * values["score"] / values["max_score"], 1),
                    }
                    for name, values in sorted(categories.items())
                },
            }
        )

    models = []
    for model, runs in sorted(scored_models.items()):
        runs.sort(key=lambda result: result["run"])
        models.append(
            {
                "model": model,
                "runs": runs,
                "mean_percent": round(
                    sum(result["percent"] for result in runs) / len(runs),
                    1,
                ),
            }
        )
    return {"benchmark_id": challenge["benchmark_id"], "models": models}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--results", required=True, type=Path, help="Local JSONL response file")
    parser.add_argument("--report", type=Path, help="Write summary JSON to this path")
    args = parser.parse_args()

    try:
        challenge, answer_key = load_benchmark()
        report = score_records(read_results(args.results), challenge, answer_key)
        rendered = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
        if args.report:
            args.report.write_text(rendered, encoding="utf-8")
        else:
            print(rendered, end="")
    except (OSError, ValueError) as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
