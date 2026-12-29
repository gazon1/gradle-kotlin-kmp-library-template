#!/usr/bin/env bash
# Verifies that the committed workflows match the Pkl sources they are generated from.
set -euo pipefail

repo_root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd -P)
generated=$(mktemp -d)
trap 'rm -rf "$generated"' EXIT

pkl eval --multiple-file-output-path "$generated" "$repo_root/.github/pkl/workflows.pkl" >/dev/null
diff -ru "$repo_root/.github/workflows" "$generated"
