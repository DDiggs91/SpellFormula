"""Prototype of the standing-wave resonance idea (not the Bible, not the workbench).

The formula's lines form a network that vibrates as one body. On every bare stretch of line the
wave is a sine curve. The rules that tie it together:
  - the battery end is a still point (the wave does not move there);
  - an output end, and a dead end, are open (the wave is free to move there);
  - at a junction the wave has the same height on every branch, and what flows in flows out;
  - a glyph is part of the wave: a point on the line whose effect depends on how far the wave is
    from its note (in any octave). Above its note it acts like a weight (pulling the pitch down),
    below it like a spring (pushing it up), and exactly on its note it does nothing. So every mode
    is drawn toward each glyph's note, in proportion to how much the line moves where the glyph
    sits. A tritone away the effect flips: the tritone is the unstable point. Size scales it.
    (A real attached resonator does the opposite: it pushes the modes the battery can drive away
    from its note. That was tried first and rejected.)
A frequency is one of the formula's vibrations (modes) only if all of these can hold at once.

A mode that leaves any line unpowered (still along its whole length) is ignored.
Which mode the formula settles into: the one its glyphs hold best, summing for each glyph
size x influence x hold, where influence = height^2 at the glyph (highest point of the network
= 1) and hold = (1 + cos(detune)) / 2, 1 on the glyph's note and 0 a tritone away.
That mode's frequency is the resonance.

Pattern notation:
  letters  glyphs: a/b = small A/B glyph, A/B = large. The first glyph sits 1 unit from the battery.
  -        one unit of line. Trailing dashes on a branch mean the line runs on to an output.
  Y(p, q)     the line splits into 2 branches
  X(p, q, r)  the line splits into 3 branches
A branch that ends on a glyph, with no trailing dash, is a dead end: the glyph sits at its tip.
Example: a--Y(--a, --a-)

Run: python3 experiments/standing_wave.py
"""
import math

F = 620.0      # wave speed: sets how far apart the bare line's harmonics are (chain spacing = 2F / L Hz)
MU = 1.5       # how strongly a glyph of size 1 pulls the wave toward its note
SMALL, LARGE = 1.0, 2.0
RANGE = 700.0  # cents either side of A4 to search for modes

NOTES = {"a": 0.0, "b": 200.0}  # cents above A4: a = note A (upsilon), b = note B (chi)
SPLITS = {"Y": 2, "X": 3}


# ---------- Pattern parsing ----------

class Line:
    """A stretch of line from a start point (the battery or a junction) to an end.

    glyphs: (note, size, offset from the start). end: "output", "dead", or a list of branches.
    """

    def __init__(self):
        self.length, self.glyphs, self.end = 0.0, [], None


def parse(pattern):
    pattern = pattern.replace(" ", "")
    line, pos = parse_line(pattern, 0, lead=1.0)
    if pos != len(pattern):
        raise ValueError(f"unexpected {pattern[pos]!r} at {pos} in {pattern}")
    return line


def parse_line(text, pos, lead=0.0):
    line = Line()
    line.length = lead
    last_was_line = lead > 0
    while pos < len(text) and text[pos] not in ",)":
        ch = text[pos]
        if ch == "-":
            line.length += 1
            last_was_line = True
            pos += 1
        elif ch in SPLITS:
            if text[pos + 1:pos + 2] != "(":
                raise ValueError(f"{ch} must be followed by ( in {text}")
            pos += 2
            branches = []
            while True:
                branch, pos = parse_line(text, pos)
                branches.append(branch)
                if text[pos] == ")":
                    pos += 1
                    break
                pos += 1  # comma
            if len(branches) != SPLITS[ch]:
                raise ValueError(f"{ch} needs {SPLITS[ch]} branches, got {len(branches)} in {text}")
            line.end = branches
            return line, pos
        elif ch.lower() in NOTES:
            line.glyphs.append((NOTES[ch.lower()], LARGE if ch.isupper() else SMALL, line.length))
            last_was_line = False
            pos += 1
        else:
            raise ValueError(f"unknown symbol {ch!r} in {text}")
    line.end = "output" if last_was_line else "dead"
    return line, pos


def all_glyphs(line):
    """Every glyph as (note, size, line, offset), in the order written."""
    out = [(note, size, line, off) for note, size, off in line.glyphs]
    if isinstance(line.end, list):
        for branch in line.end:
            out += all_glyphs(branch)
    return out


# ---------- The wave on the network ----------
# A wave state at a point is (u, d): its height and its slope looking away from the battery.
# Solving starts at the far ends and works back toward the battery.

K_LO = math.pi * 440 * 2 ** (-RANGE / 1200) / (2 * F)
K_HI = math.pi * 440 * 2 ** (RANGE / 1200) / (2 * F)


def back(state, k, x):
    """Moves a state a distance x back toward the battery along bare line."""
    u, d = state
    c, s = math.cos(k * x), math.sin(k * x)
    return u * c - d / k * s, d * c + u * k * s


def detune(note, k):
    """How far the wave is above the glyph's note, as a fraction of an octave in -1/2..1/2."""
    cents = 1200 * math.log2(2 * F * k / math.pi / 440) - note
    return cents / 1200 - round(cents / 1200)


def cross(state, k, note, size):
    """Passes a state back across a glyph: the height carries on, the slope jumps.

    A positive jump acts like a weight (lowers the pitch), a negative one like a spring.
    """
    u, d = state
    return u, d + MU * size * k * k * math.sin(2 * math.pi * detune(note, k)) * u


def end_state(line, k):
    if not isinstance(line.end, list):
        return 1.0, 0.0  # output or dead end: open
    starts = [start_state(b, k) for b in line.end]
    # Same height on every branch, flow in = flow out. Products avoid dividing by a zero height.
    u = math.prod(s[0] for s in starts)
    d = sum(starts[i][1] * math.prod(s[0] for j, s in enumerate(starts) if j != i) for i in range(len(starts)))
    return u, d


def walk(line, k, visit=None):
    """Works a state from the line's far end back to its start, crossing glyphs on the way.

    visit(kind, ...) is told about each bare stretch ("bare", state at its far end, length) and
    each glyph ("glyph", note, size, offset, height) as they are passed.
    """
    state = end_state(line, k)
    pos = line.length
    for note, size, off in sorted(line.glyphs, key=lambda g: -g[2]):
        if visit:
            visit("bare", state, pos - off)
        state = back(state, k, pos - off)
        if visit:
            visit("glyph", note, size, off, state[0])
        state = cross(state, k, note, size)
        pos = off
    if visit:
        visit("bare", state, pos)
    return back(state, k, pos)


def start_state(line, k):
    return walk(line, k)


def modes(root):
    """Wave numbers where the battery end can be still: the formula's modes.

    Modes where the battery's own line does not move at all (for example, two identical
    branches swinging against each other) are missed. The battery cannot drive those anyway.
    """
    steps = 40000
    found = []
    prev_k, prev_u = K_LO, start_state(root, K_LO)[0]
    for i in range(1, steps + 1):
        k = K_LO + (K_HI - K_LO) * i / steps
        u = start_state(root, k)[0]
        if prev_u * u < 0:
            a, b, ua = prev_k, k, prev_u
            for _ in range(60):
                m = (a + b) / 2
                um = start_state(root, m)[0]
                if ua * um <= 0:
                    b = m
                else:
                    a, ua = m, um
            found.append((a + b) / 2)
        prev_k, prev_u = k, u
    return found


UNPOWERED = 1e-3  # a line whose highest point is below this share of the network's is unpowered


def heights(root, k):
    """The wave height at each glyph, with the highest point of the whole network = 1.

    Returns None if any line is unpowered (stays still) in this mode.
    """
    found = {"peak": 0.0, "glyphs": {}, "lines": []}

    def visit_line(line, scale):
        top = [0.0]

        def visit(kind, *args):
            if kind == "bare":
                state, length = args
                steps = max(1, int(length / 0.01))
                for i in range(steps + 1):
                    top[0] = max(top[0], abs(back(state, k, length * i / steps)[0] * scale))
            else:
                note, size, off, u = args
                found["glyphs"][(id(line), off)] = u * scale
        walk(line, k, visit)
        found["lines"].append(top[0])
        found["peak"] = max(found["peak"], top[0])
        if isinstance(line.end, list):
            starts = [start_state(b, k) for b in line.end]
            for i, branch in enumerate(line.end):
                visit_line(branch, scale * math.prod(s[0] for j, s in enumerate(starts) if j != i))

    visit_line(root, 1.0)
    if min(found["lines"]) < UNPOWERED * found["peak"]:
        return None
    return {key: (u / found["peak"]) ** 2 for key, u in found["glyphs"].items()}


def settle(pattern):
    root = parse(pattern)
    glyphs = all_glyphs(root)
    best = None
    for k in modes(root):
        h = heights(root, k)
        if h is None:
            continue  # a mode that leaves a line unpowered is ignored
        influence = [h[(id(line), off)] for _, _, line, off in glyphs]
        hold = [(1 + math.cos(2 * math.pi * detune(note, k))) / 2 for note, _, _, _ in glyphs]
        score = sum(size * i * c for (_, size, _, _), i, c in zip(glyphs, influence, hold))
        if best is None or score > best["score"]:
            cents = 1200 * math.log2(2 * F * k / math.pi / 440)
            best = {"resonance": cents, "score": score, "influence": influence, "hold": hold}
    return best


CASES = [
    "a---a-", "b---b-", "a-----a-", "a---b-", "a-----b-", "b---a-", "b-----a-",
    "A---A-", "A---a-", "A---b-", "A---B-",
    "a---a---",
    "a--Y(--a, --a-)",
    "a--X(--a, --a, --a-)",
    "a--X(--a-, --a-, --a-)",
]

if __name__ == "__main__":
    values = []
    print(f"{'case':<24}{'resonance':>22}  glyphs in order written: influence/hold")
    for pattern in CASES:
        r = settle(pattern)
        if r is None:
            print(f"{pattern:<24}  no powered mode in range")
            continue
        hz = 440 * 2 ** (r["resonance"] / 1200)
        values.append(round(r["resonance"], 1))
        print(f"{pattern:<24}{hz:9.2f} Hz ({r['resonance']:+7.1f}¢)  "
              + ", ".join(f"{i:.2f}/{c:.2f}" for i, c in zip(r["influence"], r["hold"])))
    print("all distinct:", len(set(values)) == len(values))
