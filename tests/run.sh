#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
src=app/src/main/java/ir/arnika/fintoagent
kotlinc "$src/Engine.kt" "$src/LearningRules.kt" "$src/CorrectionRules.kt" "$src/BatchRules.kt" app/src/test/java/EngineTest.kt -include-runtime -d "$out/tests.jar"
java -jar "$out/tests.jar"
