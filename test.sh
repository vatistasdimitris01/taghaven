#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
javac -d "$OUT" src/io/taghaven/protect/{DnsWire,Commitment,TagCode,TagIdentifier,Type2Layout}.java tests/Checks.java
java -cp "$OUT" io.taghaven.protect.Checks
