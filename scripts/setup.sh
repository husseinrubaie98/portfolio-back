#!/bin/sh
# First-time setup: creates the SQLite database at $SQLITE_DB_PATH. Safe to re-run.
set -eu
: "${SQLITE_DB_PATH:?SQLITE_DB_PATH must be set}"
mkdir -p "$(dirname "$SQLITE_DB_PATH")"
[ -e "$SQLITE_DB_PATH" ] || : > "$SQLITE_DB_PATH"
echo "Database ready: $SQLITE_DB_PATH"
