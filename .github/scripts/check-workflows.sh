#!/bin/sh
set -eu
generated=$(mktemp -d)
trap 'rm -rf "$generated"' EXIT
pkl eval --multiple-file-output-path "$generated" .github/pkl/workflows.pkl >/dev/null
diff -ru .github/workflows "$generated"
