#!/usr/bin/env bash
set -eu

if [[ ! ${JITPACK_VERSION:-} =~ ^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]; then
    echo 'JITPACK_VERSION must be an immutable vX.Y.Z release tag.' >&2
    exit 1
fi
