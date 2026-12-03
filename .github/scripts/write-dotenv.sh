#!/usr/bin/env bash
# Writes a Docker Compose .env file from every DOTENV_<NAME> environment variable, as NAME="value".
#
# Secrets must reach this script through the environment, never pasted into a workflow script:
# GitHub substitutes ${{ secrets.X }} into the script text, so the shell would run $, backticks
# and backslashes inside the value. Compose then interpolates $VAR and drops " #..." comments in
# unquoted values, so each value is double-quoted and escaped for Compose's .env parser.
# Single quotes are not an option: Compose has no way to put a ' inside a single-quoted value.
set -euo pipefail

readonly PREFIX="DOTENV_"

if [ "$#" -ne 1 ]; then
  echo "usage: $0 <output-file>" >&2
  exit 2
fi
out=$1

umask 077
: > "$out"

for var in $(compgen -e | grep "^${PREFIX}" | sort); do
  value=${!var}
  value=${value//\\/\\\\}
  value=${value//\"/\\\"}
  value=${value//\$/\$\$}
  value=${value//$'\n'/\\n}
  printf '%s="%s"\n' "${var#"$PREFIX"}" "$value" >> "$out"
done
