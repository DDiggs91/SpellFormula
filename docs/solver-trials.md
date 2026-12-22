# Solver trials

A record of each attempt to make the simulator faster. **Circuit plate** (169 nodes, about 900 equations) is the main test case because it is the slowest saved formula. The other seven saved formulas check that a fix for the big one doesn't slow down or break the small ones.

To run a trial, change the solver, then:

```bash
tools/benchmark.sh                                         # Circuit plate only, while trying things out
tools/benchmark.sh --record "Title" --note "What changed"  # everything, added to this page as a new trial
```

## How to read the results

- **Time:** the middle one of several runs, leaving out the first, which includes Java's warm-up. The range shows how steady the runs were.
- **Limited Java:** the same work with Java's full optimizer turned off (`-XX:TieredStopAtLevel=1`), which is how `mvn spring-boot:run` starts it by default. Circuit plate is run only once this way.
- **Processor time:** time summed over all cores. If the time drops but this doesn't, the work was only spread out better.
- **Solves:** how many times the whole system of equations was worked through. This doesn't depend on the machine.
- **Answer:** "same" means every vibration in range was found and the whole report matches the original solver's: pitches within 0.001 cents, and strengths, shares and loudness within 0.00001. A trial that gets a different answer is not a success, however fast it is.

The formulas are copies kept in `engine/src/test/resources/benchmark/`, so editing a saved formula doesn't change the test. They use the default physics settings, not `config/physics.properties`. If a physics rule changes on purpose, the reference answers there must be saved again (see the top of `tools/benchmark.sh`), and times from before and after can't be compared directly.

The normal build also checks the seven smaller formulas' answers (`SolverReferenceTest`).

## Summary

"Others" is the seven smaller formulas added together. Times are for normal Java unless marked limited.

| Trial | Date | What | Circuit plate | Circuit plate, limited | Solves | Others | Answer |
|--:|---|---|--:|--:|--:|--:|---|
| 0 | 2026-12-22 | Baseline | 54.1 s | 216.2 s | 16,059 | 2.52 s | same |
<!-- benchmark: new summary rows go above this line -->

## Trial 0: Baseline

The solver as it was, before any speed work. It counts vibrations at 4,001 evenly spaced pitches, then halves the interval around each one about 30 times. Every solve treats the system as a full matrix.

| Formula | Nodes | Equations | Vibrations | Solves | Time | Range | Processor time | Limited Java | Answer |
|---|--:|--:|--:|--:|--:|---|--:|--:|---|
| Alpha staff | 6 | 93 | 45 | 5,362 | 0.030 s | 0.026 s–0.077 s, 14 runs | 0.34 s | 0.044 s | same |
| Circuit plate | 169 | 904 | 393 | 16,059 | 54.1 s | 54.1 s–54.2 s, 2 runs | 683.5 s | 216.2 s | same |
| Lighthouse | 22 | 264 | 117 | 7,310 | 0.57 s | 0.52 s–0.68 s, 9 runs | 7.34 s | 2.29 s | same |
| Orrery | 23 | 256 | 114 | 7,073 | 0.56 s | 0.51 s–0.59 s, 9 runs | 6.76 s | 2.17 s | same |
| Portal gate | 20 | 265 | 115 | 7,411 | 0.61 s | 0.55 s–0.68 s, 8 runs | 7.91 s | 2.28 s | same |
| Stepped temple | 24 | 235 | 104 | 7,175 | 0.44 s | 0.38 s–0.53 s, 12 runs | 5.75 s | 1.74 s | same |
| Storm hammer | 27 | 182 | 78 | 6,381 | 0.20 s | 0.19 s–0.23 s, 14 runs | 2.53 s | 0.69 s | same |
| Twin serpent staff | 20 | 139 | 61 | 5,858 | 0.11 s | 0.098 s–0.13 s, 14 runs | 1.34 s | 0.33 s | same |

| Circuit plate stage | Time | Part of total | Solves |
|---|--:|--:|--:|
| setup | 0.014 s | 0% | 0 |
| scan | 11.8 s | 22% | 4,001 |
| refine | 38.6 s | 71% | 11,665 |
| shapes | 3.02 s | 6% | 393 |
| choose | 0.73 s | 1% | 0 |

Largest difference from the reference: 0.0e+00 cents in pitch, 0.0e+00 in levels, 0.0e+00 cents in pushes, 0.0e+00 in waves.

Machine: 16 threads, Java 25, 1% busy with other work at the start.
