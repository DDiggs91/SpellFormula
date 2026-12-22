#!/usr/bin/env bash
# Times the solver and checks its answers against the original solver's.
#
#   tools/benchmark.sh                      Circuit plate only: for trying things out
#   tools/benchmark.sh --only "Orrery"      one other formula
#   tools/benchmark.sh --all                every benchmark formula, also in the limited Java that spring-boot:run uses
#   tools/benchmark.sh --record "Title" --note "What changed"
#                                           the same as --all, and adds it to docs/solver-trials.md as a new trial
#   tools/benchmark.sh --save-reference     saves the current answers as the right ones (delete the old files first)
#
# Exit code: 0 same answers, 1 an answer differs, 2 the machine is too busy to record a trial.
# Leave the machine alone while it runs: other work makes the times too long.
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -q -pl engine test-compile dependency:build-classpath -Dmdep.outputFile=target/benchmark-classpath.txt
exec flock /tmp/solver-benchmark.lock java -cp "engine/target/test-classes:engine/target/classes:$(cat engine/target/benchmark-classpath.txt)" \
    com.example.spellformula.benchmark.SolverBenchmark "$@"
