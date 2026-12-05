from __future__ import annotations

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

import score_benchmark


class BenchmarkScoringTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.challenge, cls.answer_key = score_benchmark.load_benchmark()
        cls.cases = cls.challenge["cases"]
        cls.cases_by_id = {case["id"]: case for case in cls.cases}

    def complete_run(self) -> list[dict[str, object]]:
        records = []
        for case in self.cases:
            record: dict[str, object] = {
                "model": "fixture",
                "run": 1,
                "case_id": case["id"],
                "response": "working",
            }
            if case["scoring"] == "exact":
                record["response"] = self.answer_key["cases"][case["id"]][
                    "accepted_final_lines"
                ][0]
            else:
                record["manual_score"] = case["max_score"]
            records.append(record)
        return records

    def test_exact_and_manual_scores_aggregate_by_category(self) -> None:
        report = score_benchmark.score_records(
            self.complete_run(),
            self.challenge,
            self.answer_key,
        )
        result = report["models"][0]["runs"][0]
        self.assertEqual(self.challenge["benchmark_id"], report["benchmark_id"])
        self.assertEqual(result["score"], result["max_score"])
        self.assertEqual(result["percent"], 100.0)
        self.assertEqual(
            set(result["categories"]),
            {"logic", "math", "coding"},
        )

    def test_rejects_incomplete_run(self) -> None:
        with self.assertRaisesRegex(ValueError, "incomplete run"):
            score_benchmark.score_records(
                self.complete_run()[:-1],
                self.challenge,
                self.answer_key,
            )

    def test_rejects_duplicate_case(self) -> None:
        records = self.complete_run()
        records.append(dict(records[0]))
        with self.assertRaisesRegex(ValueError, "duplicate result"):
            score_benchmark.score_records(records, self.challenge, self.answer_key)

    def test_rejects_manual_score_outside_rubric(self) -> None:
        records = self.complete_run()
        manual_record = next(
            record
            for record in records
            if self.cases_by_id[record["case_id"]]["scoring"] == "manual"
        )
        manual_record["manual_score"] = 99
        with self.assertRaisesRegex(ValueError, "manual_score"):
            score_benchmark.score_records(records, self.challenge, self.answer_key)

    def test_rejects_non_string_case_id(self) -> None:
        records = self.complete_run()
        records[0]["case_id"] = []
        with self.assertRaisesRegex(ValueError, "unknown case_id"):
            score_benchmark.score_records(records, self.challenge, self.answer_key)

    def test_exact_case_uses_only_the_final_nonempty_line(self) -> None:
        records = self.complete_run()
        records[0]["response"] = "The result is uncertain.\n**VALID**"
        report = score_benchmark.score_records(records, self.challenge, self.answer_key)
        self.assertEqual(report["models"][0]["runs"][0]["score"], 21)


if __name__ == "__main__":
    unittest.main()
