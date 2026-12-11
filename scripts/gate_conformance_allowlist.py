#!/usr/bin/env python3
"""Fail CI only on conformance failures that are not in the allowlist.

Usage:
  gate_conformance_allowlist.py <results.json> <allowlist.txt>
"""

from __future__ import print_function

import json
import sys


def load_allowlist(path):
    allowed = set()
    with open(path, "r") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            allowed.add(line)
    return allowed


def main(argv):
    if len(argv) != 3:
        print("Usage: {} <results.json> <allowlist.txt>".format(argv[0]), file=sys.stderr)
        return 2

    with open(argv[1], "r") as f:
        results = json.load(f)
    allowlist = load_allowlist(argv[2])

    unexpected = []
    allowlisted_failures = []
    passed_but_allowlisted = []
    passed = []

    for entry in results:
        test_id = entry.get("test_id") or entry.get("name") or "<unknown>"
        ok = bool(entry.get("success"))
        if ok:
            passed.append(test_id)
            if test_id in allowlist:
                passed_but_allowlisted.append(test_id)
        else:
            if test_id in allowlist:
                allowlisted_failures.append(test_id)
            else:
                unexpected.append(test_id)

    print("Conformance summary: {} passed, {} allowlisted failures, {} unexpected failures"
          .format(len(passed), len(allowlisted_failures), len(unexpected)))
    if allowlisted_failures:
        print("Allowlisted failures: {}".format(", ".join(sorted(allowlisted_failures))))
    if passed_but_allowlisted:
        print("NOTE: allowlisted but now passing (remove from allowlist): {}"
              .format(", ".join(sorted(passed_but_allowlisted))))
    if unexpected:
        print("Unexpected failures: {}".format(", ".join(sorted(unexpected))), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
