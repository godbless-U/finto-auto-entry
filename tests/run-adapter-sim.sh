#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
src=app/src/main/java/ir/arnika/fintoagent
kotlinc "$src/Engine.kt" "$src/LearningRules.kt" "$src/CorrectionRules.kt" "$src/BatchRules.kt" "$src/BatchSession.kt" "$src/CorrectionBatchAdapter.kt" tests/adapter_sim/*.kt -include-runtime -d "$out/sim.jar"
java -jar "$out/sim.jar"
