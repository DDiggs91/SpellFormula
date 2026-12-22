#!/usr/bin/env bash
# Tries the solver on one benchmark formula, once Java is warm, and checks the answer. Waits its turn
# if another copy (in any worktree) is timing. For trying things out; tools/benchmark.sh records trials.
#   tools/quick.sh ["Circuit plate"]      extra Java options go in JAVA_OPTS
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -q -o -pl engine test-compile dependency:build-classpath -Dmdep.outputFile=target/benchmark-classpath.txt
exec flock /tmp/solver-benchmark.lock timeout 200 java ${JAVA_OPTS:-} \
    -cp "engine/target/test-classes:engine/target/classes:$(cat engine/target/benchmark-classpath.txt)" \
    com.example.spellformula.benchmark.SolverBenchmark --only "${1:-Circuit plate}"
