# First-time setup: creates the SQLite database at $env:SQLITE_DB_PATH. Safe to re-run.
$ErrorActionPreference = 'Stop'
$path = $env:SQLITE_DB_PATH
if (-not $path) { throw 'SQLITE_DB_PATH must be set' }
$dir = Split-Path -Parent $path
if ($dir) { New-Item -ItemType Directory -Force $dir | Out-Null }
if (-not (Test-Path $path)) { New-Item -ItemType File $path | Out-Null }
"Database ready: $path"
