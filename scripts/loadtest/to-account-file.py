#!/usr/bin/env python3
"""Turns the batch token response of POST /internal/load-test-tokens into the account file the
realistic load test reads (UTF-8 CSV, header userUuid,accessToken,expiresAt).

Usage: scripts/loadtest/to-account-file.py <tokens.json> <accounts.csv>

The response carries one expiry for the whole batch, so every row gets it; the simulation refuses
to start when any token would expire before the stage ends.
"""
import csv
import json
import sys

HEADER = ["userUuid", "accessToken", "expiresAt"]


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    with open(sys.argv[1], encoding="utf-8") as source:
        response = json.load(source)
    expires_at = response["expiresAt"]
    accounts = response["accounts"]
    with open(sys.argv[2], "w", encoding="utf-8", newline="") as target:
        writer = csv.writer(target, lineterminator="\n")
        writer.writerow(HEADER)
        for account in accounts:
            writer.writerow([account["userUuid"], account["accessToken"], expires_at])
    print(f"{len(accounts)} accounts, tokens valid until {expires_at} -> {sys.argv[2]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
