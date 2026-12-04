#!/usr/bin/env python3
"""Verify the vendored llama.cpp pin is consistent across the repository.

Cross-checks the pin documented in app/src/main/cpp/VENDOR.md against the
LLAMA_PIN value vendored by .github/workflows/android-build.yml. The workflow
must pin a full 40-character SHA-1; VENDOR.md may document the short form as
long as it is a prefix of the workflow pin. Offline check: no network access,
so it is safe to run in every CI job. This is a drift guard, not a CVE scan;
the upstream-advisory cross-check procedure is documented in issue #2 and
docs/quality-gates.md.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VENDOR_MD = ROOT / "app/src/main/cpp/VENDOR.md"
WORKFLOW = ROOT / ".github/workflows/android-build.yml"
FULL_SHA = re.compile(r"^[0-9a-f]{40}$")


def vendor_pin() -> str | None:
    text = VENDOR_MD.read_text(encoding="utf-8")
    match = re.search(r"Verified pin: `([0-9a-f]+)`", text)
    return match.group(1) if match else None


def workflow_pin() -> str | None:
    text = WORKFLOW.read_text(encoding="utf-8")
    match = re.search(r'LLAMA_PIN="([0-9a-f]+)"', text)
    return match.group(1) if match else None


def main() -> int:
    errors: list[str] = []
    vendor = vendor_pin()
    workflow = workflow_pin()

    if workflow is None or not FULL_SHA.match(workflow):
        errors.append(
            ".github/workflows/android-build.yml must define LLAMA_PIN as a full 40-hex SHA"
        )
    if vendor is None:
        errors.append("app/src/main/cpp/VENDOR.md must document 'Verified pin: `<sha>`'")

    if not errors and workflow is not None and vendor is not None:
        if not workflow.startswith(vendor):
            errors.append(
                f"Pin drift: VENDOR.md documents {vendor!r} but the CI vendor step pins "
                f"{workflow[:12]}... - update both together per VENDOR.md"
            )

    if errors:
        print("Vendor-pin consistency check failed:", file=sys.stderr)
        for error in errors:
            print(f" - {error}", file=sys.stderr)
        return 1

    print(f"Vendor pin consistent: {workflow[:12]} (VENDOR.md matches CI LLAMA_PIN)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
