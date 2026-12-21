// The flat views' waves, drawn so they join up where lines meet.
//
// A wave is drawn to one side of its line, by its height at each sample. Which side is "plus" depends
// on the way the line runs, so two lines meeting at a point could swing opposite ways, and at a bend
// they swing at an angle to each other. So: each line's side is chosen to agree with the lines it
// meets, and near a shared point every wave turns to that point's own direction (the average of the
// lines' directions there), as the 3D view does.

/** A screen point and the index of the line sample it came from. */
export type Sample = [number, number, number];
type P2 = [number, number];

/** One line's wave, as screen runs (split at seams) with the wave height per sample. */
export interface WaveLine {
  from: string;
  to: string;
  runs: Sample[][];
  wave: number[];
}

/** The unit direction across a line from a to b ("plus" side), or [0, 0] if they are the same point. */
function across(a: Sample | undefined, b: Sample | undefined): P2 {
  if (!a || !b) return [0, 0];
  const dx = b[0] - a[0], dy = b[1] - a[1], len = Math.hypot(dx, dy);
  return len < 1e-9 ? [0, 0] : [dy / len, -dx / len];
}

const unit = (v: P2): P2 => {
  const n = Math.hypot(v[0], v[1]);
  return n < 1e-9 ? [0, 0] : [v[0] / n, v[1] / n];
};

/** Where a line ends on the screen, by node and place (an object's net may show one point twice). */
function endKey(node: string, s: Sample | undefined): string {
  return s ? `${node}@${Math.round(s[0])},${Math.round(s[1])}` : node;
}

interface End {
  line: number;
  key: string;
  dir: P2;
}

/**
 * The wave polylines for each line (one per run), joined up where lines meet. waveHeight is the
 * pixels of a wave's highest point, blend the pixels over which a wave turns near a shared point.
 */
export function wavePolylines(lines: WaveLine[], waveHeight: number, blend: number): P2[][][] {
  // Each end of each line, with its own "plus" direction there.
  const ends: End[][] = lines.map((l, i) => {
    const first = l.runs[0] ?? [], last = l.runs[l.runs.length - 1] ?? [];
    return [
      { line: i, key: endKey(l.from, first[0]), dir: across(first[0], first[1]) },
      { line: i, key: endKey(l.to, last[last.length - 1]), dir: across(last[last.length - 2], last[last.length - 1]) },
    ];
  });
  const byKey = new Map<string, End[]>();
  for (const e of ends.flat()) (byKey.get(e.key) ?? byKey.set(e.key, []).get(e.key)!).push(e);

  // Choose each line's side so it agrees with the lines it meets (walking out from each line in turn).
  const flip = lines.map(() => 0);
  for (let start = 0; start < lines.length; start++) {
    if (flip[start] !== 0) continue;
    flip[start] = 1;
    const queue = [start];
    while (queue.length) {
      const i = queue.shift()!;
      for (const mine of ends[i] ?? []) {
        for (const other of byKey.get(mine.key) ?? []) {
          if (flip[other.line] !== 0) continue;
          const agree = (mine.dir[0] * other.dir[0] + mine.dir[1] * other.dir[1]) * flip[i]!;
          flip[other.line] = agree < 0 ? -1 : 1;
          queue.push(other.line);
        }
      }
    }
  }

  // Each shared point's direction: the average of its lines' directions there (sides chosen).
  const shared = new Map<string, P2>();
  for (const [key, group] of byKey) {
    if (group.length < 2) continue;
    const sum: P2 = [0, 0];
    for (const e of group) {
      sum[0] += e.dir[0] * flip[e.line]!;
      sum[1] += e.dir[1] * flip[e.line]!;
    }
    const d = unit(sum);
    shared.set(key, d[0] === 0 && d[1] === 0 ? [group[0]!.dir[0] * flip[group[0]!.line]!, group[0]!.dir[1] * flip[group[0]!.line]!] : d);
  }

  return lines.map((l, i) => {
    const sign = flip[i]!, [startEnd, endEnd] = ends[i]!;
    const atStart = startEnd ? shared.get(startEnd.key) : undefined, atEnd = endEnd ? shared.get(endEnd.key) : undefined;
    // How far along the line (in pixels) each sample is, across all its runs.
    const along: number[][] = [];
    let total = 0;
    for (const run of l.runs) {
      along.push(run.map((p, k) => {
        const prev = run[k - 1];
        if (prev) total += Math.hypot(p[0] - prev[0], p[1] - prev[1]);
        return total;
      }));
    }
    const b = Math.min(blend, total / 2);
    return l.runs.map((run, r) => run.map(([x, y, q], k): P2 => {
      const own = across(run[Math.max(0, k - 1)], run[Math.min(run.length - 1, k + 1)]);
      const d = along[r]![k]!;
      const sa = atStart && b > 0 ? Math.max(0, 1 - d / b) : 0, sb = atEnd && b > 0 ? Math.max(0, 1 - (total - d) / b) : 0;
      const keep = Math.max(0, 1 - sa - sb);
      // A line seen end-on (straight down a box's side, from above) has no way across of its own:
      // it takes the direction of the points it joins.
      const dir = total < 1e-6 ? unit([(atStart?.[0] ?? 0) + (atEnd?.[0] ?? 0), (atStart?.[1] ?? 0) + (atEnd?.[1] ?? 0)]) : unit([
        own[0] * sign * keep + (atStart?.[0] ?? 0) * sa + (atEnd?.[0] ?? 0) * sb,
        own[1] * sign * keep + (atStart?.[1] ?? 0) * sa + (atEnd?.[1] ?? 0) * sb,
      ]);
      const h = (l.wave[q] ?? 0) * waveHeight;
      return [x + dir[0] * h, y + dir[1] * h];
    }));
  });
}
