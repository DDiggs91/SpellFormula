"""Prototype: the whole sheet solved as one vibrating system (numpy). Not the Bible or the workbench.

Builds on experiments/standing_wave.py, adding real positions, disconnected paths and the hum's
link across gaps. With the link switched off (LINK = 0, SCORE = "glyphs"), it reproduces
standing_wave.py exactly.

Physics
  - Lines carry a wave. Each line is cut into short pieces; between points the wave is solved
    exactly, so the piece length only affects where the cross-gap link is sampled.
  - The battery end is still. Outputs and dead ends are open. Junctions: same height on every
    branch, flow in = flow out.
  - A glyph draws the wave toward its note (weight above its note, spring below), scaled by size.
  - The hum links any two points that are near each other but not already close along the same
    line, like a spring between them: strength LINK x (1/d^FADE - 1/REACH^FADE), zero beyond
    REACH. Pairs on the same piece closer than REACH along the line are not linked (the line
    already joins them). The link also stiffens the lines it joins, so a nearby line changes a
    formula even when it barely moves: kept on purpose.
    Points closer than TOUCH that are not neighbours along a line count as touching, which is not
    allowed (lines may meet only at junctions).
  - Everything is one set of equations. A frequency is a vibration (mode) of the formula if the
    equations have a solution there. One scan over frequency finds them all; no back-and-forth.

Which vibration each piece sounds
  A piece is a connected set of lines: the battery's network, or a separate path. Each piece
  sounds one vibration, chosen by
    share x hold
  share  the fraction of the mode's energy that sits in this piece
  hold   sum over the piece's glyphs of size x influence x (1 + cos(detune)) / 2, with influence =
         height^2 at the glyph (highest point in the piece = 1). 1 for a piece with no glyphs.
  Only modes the battery can drive count (drive > 0). A piece no driven mode reaches is silent.
  drive     how hard the battery pumps the mode: (its slope at the battery / k)^2 / its total energy
  loudness  drive x share for the chosen mode: how much the battery pumps into this piece.
  Drive decides whether a piece is powered and how loud it is, not its pitch: weighting the choice
  by drive was tried and rejected, because the modes glyphs hold well tend to be weakly driven.
  The run lists each piece's top TOP candidates by strength (share x hold); * marks the one it
  sounds. Close strengths mean a small change can flip the piece to another pitch.
  Every output on a piece sounds that piece's vibration. Different pieces can sound different
  vibrations: that is how one battery makes a chord.

Pattern notation (as standing_wave.py)
  letters a/b small A/B glyph, A/B large; - one unit of line; Y(p, q) and X(p, q, r) split.
  A pattern that starts with a glyph has 1 unit of line before it; one that starts with - does not.
  Trailing dashes run on to an output; a branch ending on a glyph is a dead end.
  The battery's pattern starts at (0, 0) heading along +x. Y branches leave at +-30 degrees from
  the line they split from, X branches at -45, 0 and +45 degrees.
  A separate path is (pattern, x, y) or (pattern, x, y, angle in degrees): it starts at (x, y)
  with no lead and no battery.

Run: python3 experiments/sheet.py
"""
import math

import numpy as np

F = 620.0        # wave speed (see standing_wave.py)
MU = 1.5         # glyph strength
SMALL, LARGE = 1.0, 2.0
RANGE = 700.0    # cents either side of A4 to search
LINK = 0.3       # strength of the hum's link across gaps
REACH = 5.0      # distance beyond which the link is zero (also: points closer than this along a line are not linked)
FADE = 2.0       # the link fades as 1/d^FADE (minus its value at REACH, so it reaches zero smoothly)
TOUCH = 0.25     # points closer than this (and not neighbours along a line) are touching
PIECE = 0.125    # length of the pieces lines are cut into
SCORE = "share"  # "share": share x hold (above). "glyphs": standing_wave.py's rule, for checking.
UNDRIVEN = 1e-12  # a mode whose drive is below this share of the strongest drive is undriven

NOTES = {"a": 0.0, "b": 200.0}
SPLITS = {"Y": (-30.0, 30.0), "X": (-45.0, 0.0, 45.0)}
K_LO = math.pi * 440 * 2 ** (-RANGE / 1200) / (2 * F)
K_HI = math.pi * 440 * 2 ** (RANGE / 1200) / (2 * F)


# ---------- Parsing (same notation as standing_wave.py) ----------

class Line:
    def __init__(self):
        self.length, self.glyphs, self.end = 0.0, [], None


def parse(pattern, lead):
    pattern = pattern.replace(" ", "")
    lead = lead if pattern[:1] not in ("-", "") else 0.0
    line, pos = parse_line(pattern, 0, lead)
    if pos != len(pattern):
        raise ValueError(f"unexpected {pattern[pos]!r} in {pattern}")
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
            pos += 2
            branches = []
            while True:
                branch, pos = parse_line(text, pos)
                branches.append(branch)
                pos += 1
                if text[pos - 1] == ")":
                    break
            if len(branches) != len(SPLITS[ch]):
                raise ValueError(f"{ch} needs {len(SPLITS[ch])} branches in {text}")
            line.end = (ch, branches)
            return line, pos
        elif ch.lower() in NOTES:
            line.glyphs.append((NOTES[ch.lower()], LARGE if ch.isupper() else SMALL, line.length))
            last_was_line = False
            pos += 1
        else:
            raise ValueError(f"unknown symbol {ch!r} in {text}")
    line.end = "output" if last_was_line else "dead"
    return line, pos


# ---------- Laying the formula out as points ----------

class Sheet:
    def __init__(self):
        self.pos, self.piece = [], []   # per point
        self.elements = []              # (i, j, length)
        self.glyphs = []                # (point, note, size, label)
        self.outputs = []               # (point, piece)
        self.battery = None
        self.pieces = 0

    def point(self, xy, piece):
        self.pos.append(np.array(xy, float))
        self.piece.append(piece)
        return len(self.pos) - 1

    def lay(self, line, start, angle, piece, label):
        direction = np.array([math.cos(math.radians(angle)), math.sin(math.radians(angle))])
        n = max(1, round(line.length / PIECE))
        step = line.length / n if line.length else 0.0
        points = [start]
        for i in range(1, n + 1):
            p = self.point(self.pos[start] + direction * step * i, piece)
            self.elements.append((points[-1], p, step))
            points.append(p)
        for note, size, off in line.glyphs:
            self.glyphs.append((points[round(off / step) if step else 0], note, size, label + str(len(self.glyphs))))
        end = points[-1]
        if line.end == "output":
            self.outputs.append((end, piece))
        elif isinstance(line.end, tuple):
            kind, branches = line.end
            for b, turn in zip(branches, SPLITS[kind]):
                self.lay(b, end, angle + turn, piece, label)


def build(main, extras=()):
    sheet = Sheet()
    sheet.battery = sheet.point((0.0, 0.0), 0)
    sheet.lay(parse(main, lead=1.0), sheet.battery, 0.0, 0, "g")
    for n, extra in enumerate(extras, start=1):
        pattern, x, y, *rest = extra
        start = sheet.point((x, y), n)
        sheet.lay(parse(pattern, lead=0.0), start, rest[0] if rest else 0.0, n, "g")
    sheet.pieces = len(extras) + 1
    link(sheet)
    return sheet


def link(sheet):
    """Finds the cross-gap links, and refuses lines that touch."""
    n = len(sheet.pos)
    # Distance along the lines between every pair of points in the same piece.
    along = np.full((n, n), np.inf)
    neighbours = [[] for _ in range(n)]
    for i, j, h in sheet.elements:
        neighbours[i].append((j, h))
        neighbours[j].append((i, h))
    for s in range(n):
        along[s, s] = 0.0
        stack = [s]
        while stack:
            a = stack.pop()
            for b, h in neighbours[a]:
                if along[s, b] == np.inf:
                    along[s, b] = along[s, a] + h
                    stack.append(b)
    pos = np.array(sheet.pos)
    gap = np.linalg.norm(pos[:, None, :] - pos[None, :, :], axis=2)
    candidates = (along >= REACH) & (gap < REACH)
    np.fill_diagonal(candidates, False)
    touching = candidates & (gap < TOUCH)
    if touching.any():
        i, j = np.argwhere(touching)[0]
        raise ValueError(f"lines touch near {pos[i].round(2)} and {pos[j].round(2)}: join them with a junction or move them apart")
    weight = np.zeros(n)
    for i, j, h in sheet.elements:
        weight[i] += h / 2
        weight[j] += h / 2
    strength = np.where(candidates, LINK * (1 / np.maximum(gap, TOUCH) ** FADE - 1 / REACH ** FADE), 0.0)
    sheet.link = strength * weight[:, None] * weight[None, :]


# ---------- The equations and their solutions ----------

def detune(note, k):
    cents = 1200 * math.log2(2 * F * k / math.pi / 440) - note
    return cents / 1200 - round(cents / 1200)


def matrix(sheet, k):
    """Sum of outward slopes at every point (+ glyph and link terms) = 0, battery removed."""
    n = len(sheet.pos)
    a = np.zeros((n, n))
    for i, j, h in sheet.elements:
        c, s = math.cos(k * h), math.sin(k * h)
        a[i, i] -= k * c / s
        a[j, j] -= k * c / s
        a[i, j] += k / s
        a[j, i] += k / s
    for p, note, size, _ in sheet.glyphs:
        a[p, p] += MU * size * k * k * math.sin(2 * math.pi * detune(note, k))
    a += sheet.link
    a -= np.diag(sheet.link.sum(axis=1))
    keep = [i for i in range(n) if i != sheet.battery]
    return a[np.ix_(keep, keep)], keep


def negatives(sheet, k):
    return int((np.linalg.eigvalsh(matrix(sheet, k)[0]) < 0).sum())


def modes(sheet, steps=2000):
    """Every vibration in range, as (wave number, how many share it)."""
    found = []

    def split(a, ca, b, cb):
        if ca == cb:
            return
        if b - a < 1e-11:
            found.append((b, abs(cb - ca)))
            return
        m = (a + b) / 2
        cm = negatives(sheet, m)
        split(a, ca, m, cm)
        split(m, cm, b, cb)

    ks = np.linspace(K_LO, K_HI, steps + 1)
    counts = [negatives(sheet, k) for k in ks]
    for i in range(steps):
        split(ks[i], counts[i], ks[i + 1], counts[i + 1])
    return found


def shapes(sheet, k, count):
    a, keep = matrix(sheet, k)
    values, vectors = np.linalg.eigh(a)
    out = []
    for idx in np.argsort(np.abs(values))[:count]:
        u = np.zeros(len(sheet.pos))
        u[keep] = vectors[:, idx]
        out.append(u)
    return out


def cents_of(k):
    return 1200 * math.log2(2 * F * k / math.pi / 440)


def solve(main, extras=()):
    sheet = build(main, extras)
    piece = np.array(sheet.piece)
    options = [[] for _ in range(sheet.pieces)]
    first = next(j if i == sheet.battery else i for i, j, _ in sheet.elements if sheet.battery in (i, j))
    first_h = next(h for i, j, h in sheet.elements if sheet.battery in (i, j))
    found = []
    for k, count in modes(sheet):
        for u in shapes(sheet, k, count):
            energy = np.zeros(sheet.pieces)
            for i, j, h in sheet.elements:
                energy[piece[i]] += h * (u[i] ** 2 + u[j] ** 2) / 2
            total = energy.sum()
            slope = k * u[first] / math.sin(k * first_h)
            drive = slope ** 2 / (k * k * total)
            found.append((k, u, energy, total, drive))
    top_drive = max((f[4] for f in found), default=0.0)
    for k, u, energy, total, drive in found:
        if drive <= UNDRIVEN * top_drive:
            continue
        for c in range(sheet.pieces):
            peak = np.abs(u[piece == c]).max()
            if peak == 0:
                continue
            glyphs = [(lbl, size, (u[p] / peak) ** 2, (1 + math.cos(2 * math.pi * detune(note, k))) / 2)
                      for p, note, size, lbl in sheet.glyphs if piece[p] == c]
            hold = sum(size * i * h for _, size, i, h in glyphs) if glyphs else 1.0
            share = energy[c] / total
            if SCORE == "glyphs":
                score = hold if c == 0 else 0.0
            else:
                score = share * hold
            if score > 0:
                options[c].append({"cents": cents_of(k), "score": score, "share": share, "drive": drive,
                                   "loudness": drive * share, "influence": [round(i, 2) for _, _, i, _ in glyphs]})
    for c in range(sheet.pieces):
        options[c].sort(key=lambda o: -o["score"])
    best = [o[0] if o else None for o in options]
    return sheet, best, options


def hz(cents):
    return 440 * 2 ** (cents / 1200)


CASES = [
    ("a---a-", ()), ("b---b-", ()), ("a-----a-", ()), ("a---b-", ()), ("a-----b-", ()),
    ("b---a-", ()), ("b-----a-", ()), ("A---A-", ()), ("A---a-", ()), ("A---b-", ()), ("A---B-", ()),
    ("a---a---", ()),
    ("a--Y(--a, --a-)", ()),
    ("a--X(--a, --a, --a-)", ()),
    ("a--X(--a-, --a-, --a-)", ()),
    # A disconnected path running alongside: battery---a---a- with a---a beside it.
    ("---a---a-", ()),
    ("---a---a-", (("a---a", 3.0, 1.0),)),
    ("---a---a-", (("a---a", 3.0, 2.0),)),
    ("---a---a-", (("b---b", 3.0, 1.0),)),
    ("---a---a-", (("a---a", 3.0, 3.0),)),
    ("---a---a-", (("a---a", 3.0, 4.0),)),
    ("---a---a-", (("a---a", 3.0, 5.0),)),
]
TOP = 5  # how many candidate vibrations to list per piece


def label(main, extras):
    return main + "".join(f" + {e[0]}@({e[1]:g},{e[2]:g})" for e in extras)


if __name__ == "__main__":
    print(f"LINK {LINK}, REACH {REACH}, score {SCORE}")
    for main, extras in CASES:
        sheet, best, options = solve(main, extras)
        print(label(main, extras))
        for c, opts in enumerate(options):
            name = "battery piece" if c == 0 else f"path {c}"
            if not opts:
                print(f"  {name:<13} silent")
                continue
            for rank, o in enumerate(opts[:TOP]):
                print(f"  {name if rank == 0 else '':<13} {'*' if rank == 0 else ' '} {hz(o['cents']):7.2f} Hz"
                      f" ({o['cents']:+7.1f}¢)  strength {o['score']:.3f}  loud {o['loudness']:.2g}")
