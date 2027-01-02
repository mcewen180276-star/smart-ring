#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
if command -v javac >/dev/null; then
  javac -d "$OUT" app/src/main/java/com/mike/ring/RingProtocol.java app/src/main/java/com/mike/ring/RingDiscovery.java tests/ProtocolTest.java tests/DiscoveryTest.java app/src/main/java/com/mike/ring/ReadingGuide.java tests/ReadingGuideTest.java app/src/main/java/com/mike/ring/ClassHeartStream.java tests/ClassHeartStreamTest.java app/src/main/java/com/mike/ring/DashboardPresentation.java tests/DashboardPresentationTest.java
else
  java -m jdk.compiler/com.sun.tools.javac.Main -d "$OUT" app/src/main/java/com/mike/ring/RingProtocol.java app/src/main/java/com/mike/ring/RingDiscovery.java tests/ProtocolTest.java tests/DiscoveryTest.java app/src/main/java/com/mike/ring/ReadingGuide.java tests/ReadingGuideTest.java app/src/main/java/com/mike/ring/ClassHeartStream.java tests/ClassHeartStreamTest.java app/src/main/java/com/mike/ring/DashboardPresentation.java tests/DashboardPresentationTest.java
fi
java -cp "$OUT" com.mike.ring.ProtocolTest
java -cp "$OUT" com.mike.ring.DiscoveryTest
java -cp "$OUT" com.mike.ring.ReadingGuideTest
java -cp "$OUT" com.mike.ring.ClassHeartStreamTest
java -cp "$OUT" com.mike.ring.DashboardPresentationTest
python3 tests/workout_queries.py
