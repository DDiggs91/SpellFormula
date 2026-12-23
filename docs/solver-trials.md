# Solver trials

A record of each attempt to make the simulator faster. **Circuit plate** (169 nodes, about 900 equations) is the main test case because it is the slowest saved formula. The other seven saved formulas check that a fix for the big one doesn't slow down or break the small ones.

To run a trial, change the solver, then:

```bash
tools/benchmark.sh                                         # Circuit plate only, while trying things out
tools/benchmark.sh --record "Title" --note "What changed"  # everything, added to this page as a new trial
```

## How to read the results

- **Time:** the middle one of several runs, leaving out the first, which includes Java's warm-up. The range shows how steady the runs were.
- **Limited Java:** the same work with Java's full optimizer turned off (`-XX:TieredStopAtLevel=1`), which is what `mvn spring-boot:run` does by default. Circuit plate is run at least once this way. Since trial 1 the project turns the optimizer on for `spring-boot:run`, so this column is only for comparison.
- **Processor time:** time summed over all cores. If the time drops but this doesn't, the work was only spread out better.
- **Solves:** how many times the whole system of equations was worked through. This doesn't depend on the machine.
- **Answer:** "same" means every vibration in range was found and the whole report matches the original solver's: pitches within 0.001 cents, and strengths, shares and loudness within 0.00001. A trial that gets a different answer is not a success, however fast it is.

The formulas are copies kept in `engine/src/test/resources/benchmark/`, so editing a saved formula doesn't change the test. They use the default physics settings, not `config/physics.properties`. If a physics rule changes on purpose, the reference answers there must be saved again (see the top of `tools/benchmark.sh`), and times from before and after can't be compared directly.

The normal build also checks the seven smaller formulas' answers (`SolverReferenceTest`), and compares the solver with the original one on 40 random formulas (`VibrationsTest`). The original is kept in the engine's tests as `OriginalSimulator`.

## Summary

"Others" is the seven smaller formulas added together. Times are for normal Java unless marked limited.

| Trial | Date | What | Circuit plate | Circuit plate, limited | Solves | Others | Answer |
|--:|---|---|--:|--:|--:|--:|---|
| 0 | 2026-12-22 | Baseline | 54.1 s | 216.2 s | 16,059 | 2.52 s | same |
| 1 | 2026-12-23 | Small local models | 1.10 s | 2.13 s | 90 | 0.48 s | same |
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

## Trial 1: Small local models

Merged from the branch `solver/local-models`. Three changes:

- **One full solve serves many vibrations.** The range is cut into 86 windows of about five vibrations. Each window gets one full solve, which yields a small model (about 60 equations instead of 904) of everything near that pitch. The old search runs inside the small models. Each vibration found is then put back into the whole system, and the leftover error improves the model until it is negligible.
- **Nothing is taken on trust.** The whole system's own count at neighboring windows must differ by exactly the vibrations found between them. A window that fails is retried up to three times, then searched the original, slow way.
- **Cheaper details.** The arithmetic is laid out so Java can use the processor's wide instructions, and working out the pushes no longer builds the whole matrix twice for every line.

| Formula | Nodes | Equations | Vibrations | Solves | Time | Range | Processor time | Limited Java | Answer |
|---|--:|--:|--:|--:|--:|---|--:|--:|---|
| Alpha staff | 6 | 93 | 45 | 23 | 0.032 s | 0.024 s–0.046 s, 14 runs | 0.32 s | 0.044 s | same |
| Circuit plate | 169 | 904 | 393 | 90 | 1.10 s | 1.09 s–1.16 s, 4 runs | 13.9 s | 2.13 s | same |
| Lighthouse | 22 | 264 | 117 | 35 | 0.090 s | 0.073 s–0.16 s, 14 runs | 0.86 s | 0.16 s | same |
| Orrery | 23 | 256 | 114 | 34 | 0.092 s | 0.081 s–0.12 s, 14 runs | 0.81 s | 0.19 s | same |
| Portal gate | 20 | 265 | 115 | 35 | 0.082 s | 0.066 s–0.11 s, 14 runs | 0.86 s | 0.14 s | same |
| Stepped temple | 24 | 235 | 104 | 33 | 0.083 s | 0.065 s–0.12 s, 14 runs | 0.76 s | 0.15 s | same |
| Storm hammer | 27 | 182 | 78 | 29 | 0.058 s | 0.049 s–0.081 s, 14 runs | 0.64 s | 0.092 s | same |
| Twin serpent staff | 20 | 139 | 61 | 26 | 0.044 s | 0.037 s–0.070 s, 14 runs | 0.44 s | 0.083 s | same |

| Circuit plate stage | Time | Part of total | Solves |
|---|--:|--:|--:|
| setup | 0.010 s | 1% | 0 |
| search | 1.08 s | 98% | 90 |
| choose | 0.011 s | 1% | 0 |

Largest difference from the reference: 1.1e-07 cents in pitch, 2.0e-08 in levels, 2.6e-06 cents in pushes, 0.0e+00 in waves.

Machine: 16 threads, Java 25, 1% busy with other work at the start.

### What was tried on the way

Quick timings on Circuit plate, not official ones. Some were taken while other work was running.

| Step | Time | Solves |
|---|--:|--:|
| First version | 13.3 s | 321 |
| Going straight for each vibration inside the small models, instead of halving | 2.4 s | 60 |
| Adding every glyph's own response to the models | 17.5 s or more | up to 1,355 |
| Discarding false vibrations early, trusting the full counts to catch mistakes | 2.6 s | 65 |
| Smaller windows, about 5 vibrations each | 2.3 s | 90 |
| Pushes worked out from each line's own terms | 1.29 s | 90 |
| Each matrix row in an array of its own | 1.12 s | 90 |

**Weak spots**

- The error in a small model shrinks only about tenfold per correction round, so a window needs about six rounds. This is the main thing left to improve.
- When a window can't pass its check, the slow search takes over there. The answer stays right, but the time jumps: with windows of about 3 vibrations, Circuit plate took 5 s. No benchmark formula does this at the current setting, but another formula might.

## Approaches started but not finished

Five other approaches were explored at the same time and stopped early, once the one above was good enough. None got far enough to be judged, so these are not failed ideas. Their unfinished, unreviewed code is on local branches.

| Branch | Idea | Where it stopped |
|---|---|---|
| `solver/fast-kernels` | Fast matrix routines and fewer solves; it had also moved to one solve per window | Whole solver running: about 4.8 s with the same answer, by its own report, with 668 solves where it expected 45 |
| `solver/glyph-secular` | One big solve without glyphs, then the glyphs as a small correction | Whole method written, still being tested |
| `solver/fewer-unknowns` | Fewer equations for the whole range | Prototype that removes everything but the glyphs from the equations |
| `solver/wildcard` | Anything unlike the others | A solver for the lines alone, plus feasibility measurements |
| `solver/sparse-lowrank` | Compress the links between lines | Measuring how far they compress, and fast matrix routines |
