"use strict";

// ---------- State ----------

const BATTERY = -1;
const NEW_FORMULA = () => ({ battery: { x: 0, y: 0 }, nodes: [], lines: [] });
const PIECE_COLOURS = ["#3b5bdb", "#c2255c", "#2b8a3e", "#e67700", "#7048e8", "#0b7285"];
const WAVE_PX = 14;

const state = {
  formula: NEW_FORMULA(),
  glyphTypes: [],
  report: null,
  selected: null,        // null, { t: "battery" }, { t: "node", i } or { t: "line", i }
  placing: null,         // null, { kind: "glyph", type }, { kind: "joint" } or { kind: "output" }
  view: { scale: 60, ox: 120, oy: 260 },
  saved: [],
  baseline: null,
  settings: [],
};

const $ = (sel) => document.querySelector(sel);
const svg = $("#sheet");
const SVG_NS = "http://www.w3.org/2000/svg";

// ---------- Helpers ----------

function esc(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

function num(x, digits = 3) {
  if (x === null || x === undefined || Number.isNaN(x)) return "–";
  const abs = Math.abs(x);
  if (abs !== 0 && (abs < 0.001 || abs >= 1e6)) return x.toExponential(2);
  return Number(x.toPrecision(digits)).toLocaleString();
}

function cents(x) {
  if (x === null || x === undefined) return "–";
  return (x >= 0 ? "+" : "") + x.toFixed(1) + "¢";
}

function pitch(hz, note, off) {
  return hz === null || hz === undefined ? "silent" : `${num(hz, 5)} Hz · ${esc(note)} ${cents(off)}`;
}

function snap(v) {
  return $("#snap").checked ? Math.round(v * 4) / 4 : Math.round(v * 1000) / 1000;
}

function typeOf(id) {
  return state.glyphTypes.find((t) => t.id === id);
}

function el(tag, attrs = {}, text) {
  const node = document.createElementNS(SVG_NS, tag);
  for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, v);
  if (text !== undefined) node.textContent = text;
  return node;
}

async function api(path, options = {}) {
  const res = await fetch(path, { headers: { "Content-Type": "application/json" }, ...options });
  const body = await res.json();
  if (!res.ok) throw new Error(body.error || res.statusText);
  return body;
}

const pointOf = (i) => (i === BATTERY ? state.formula.battery : state.formula.nodes[i]);
const labelOf = (i) => (i === BATTERY ? "BAT" : `#${i + 1}`);
const pieceColour = (p) => PIECE_COLOURS[p % PIECE_COLOURS.length];
const pieceName = (p) => (p === 0 ? "Battery piece" : `Path ${p}`);
const isSel = (t, i) => state.selected && state.selected.t === t && (i === undefined || state.selected.i === i);

// ---------- Coordinates ----------

const toScreen = (x, y) => [x * state.view.scale + state.view.ox, y * state.view.scale + state.view.oy];

function toWorld(evt) {
  const r = svg.getBoundingClientRect();
  return [(evt.clientX - r.left - state.view.ox) / state.view.scale, (evt.clientY - r.top - state.view.oy) / state.view.scale];
}

function radius(size) {
  return Math.max(10, 14 * Math.sqrt(size));
}

// ---------- Drawing the sheet ----------

function detuneColour(d) {
  if (d === null || d === undefined) return "#9a968b";
  const hue = 130 * (1 - Math.min(1, Math.abs(d) / 100));
  return `hsl(${hue}, 55%, 42%)`;
}

// A small vertical arrow centred on (x, y): up when value > 0, a flat dash when it is about 0.
// fraction (0..1) sets its length.
function arrow(x, y, value, fraction, cls, tip) {
  const g = el("g", { class: "arrow " + cls });
  if (Math.abs(value) < 0.05) {
    g.append(el("line", { x1: x - 4, y1: y, x2: x + 4, y2: y }));
  } else {
    const len = 8 + 22 * Math.min(1, fraction);
    const dir = value > 0 ? -1 : 1; // screen y grows downward
    const tipY = y + (dir * len) / 2, tailY = y - (dir * len) / 2;
    g.append(
      el("line", { x1: x, y1: tailY, x2: x, y2: tipY - dir * 3 }),
      el("path", { d: `M ${x - 4} ${tipY - dir * 5} L ${x} ${tipY} L ${x + 4} ${tipY - dir * 5} Z` }),
    );
  }
  g.append(el("title", {}, tip));
  return g;
}

function pushTip(what, p, by) {
  if (Math.abs(p) < 0.05) return `${what} has almost no effect on its piece's pitch`;
  return `${what} pushes its piece's pitch ${p > 0 ? "up" : "down"}: ${cents(p)} per +100% ${by} (first-order estimate)`;
}

function draw() {
  svg.replaceChildren();
  const { width, height } = svg.getBoundingClientRect();
  const { scale, ox, oy } = state.view;
  const f = state.formula;
  const r = state.report;

  // Grid
  const step = scale > 90 ? 0.25 : 1;
  const x0 = Math.floor(-ox / scale), x1 = Math.ceil((width - ox) / scale);
  const y0 = Math.floor(-oy / scale), y1 = Math.ceil((height - oy) / scale);
  for (let x = x0; x <= x1; x += step) {
    const sx = x * scale + ox;
    svg.append(el("line", { x1: sx, y1: 0, x2: sx, y2: height, class: x === 0 ? "axis" : Number.isInteger(x) ? "grid-major" : "grid-minor" }));
  }
  for (let y = y0; y <= y1; y += step) {
    const sy = y * scale + oy;
    svg.append(el("line", { x1: 0, y1: sy, x2: width, y2: sy, class: y === 0 ? "axis" : Number.isInteger(y) ? "grid-major" : "grid-minor" }));
  }

  const lineResults = r && r.lines.length === f.lines.length ? r.lines : [];
  const glyphResults = r ? new Map(r.glyphs.map((g) => [g.node, g])) : new Map();
  const pushes = [...lineResults, ...glyphResults.values()].map((x) => Math.abs(x.pushCents ?? 0));
  const maxPush = Math.max(1e-9, ...pushes);

  // Lines, with the wave drawn across them
  f.lines.forEach((line, li) => {
    const a = pointOf(line.from), b = pointOf(line.to);
    if (!a || !b) return;
    const [ax, ay] = toScreen(a.x, a.y);
    const [bx, by] = toScreen(b.x, b.y);
    const res = lineResults[li];
    const colour = res ? pieceColour(res.piece) : "#8a8577";
    const g = el("g", { class: "line" + (isSel("line", li) ? " selected" : "") });
    g.append(el("line", { x1: ax, y1: ay, x2: bx, y2: by, class: "chain", stroke: colour }));
    if (res && res.wave.length && $("#waves").checked) {
      const len = Math.hypot(bx - ax, by - ay) || 1;
      const nx = -(by - ay) / len, ny = (bx - ax) / len;
      const pts = res.wave.map((h, q) => {
        const t = q / (res.wave.length - 1);
        return `${ax + (bx - ax) * t - nx * h * WAVE_PX},${ay + (by - ay) * t - ny * h * WAVE_PX}`;
      });
      g.append(el("polyline", { points: pts.join(" "), class: "wave", stroke: colour }));
    }
    const hit = el("line", { x1: ax, y1: ay, x2: bx, y2: by, class: "hit" });
    hit.append(el("title", {}, `Line ${labelOf(line.from)}→${labelOf(line.to)}`));
    hit.addEventListener("pointerdown", (e) => startDrag(e, { t: "line", i: li }));
    g.append(hit);
    svg.append(g);
    if (res && showArrows() && res.pushCents !== null) {
      svg.append(arrow((ax + bx) / 2, (ay + by) / 2 + 22, res.pushCents, Math.abs(res.pushCents) / maxPush, "push",
        pushTip(`Line ${labelOf(line.from)}→${labelOf(line.to)}`, res.pushCents, "length")));
    }
  });

  // Battery
  const [bx, by] = toScreen(f.battery.x, f.battery.y);
  const bat = el("g", { class: "battery" + (isSel("battery") ? " selected" : "") });
  bat.append(el("rect", { x: bx - 18, y: by - 12, width: 36, height: 24, rx: 4 }), el("text", { x: bx, y: by }, "BAT"));
  bat.addEventListener("pointerdown", (e) => startDrag(e, { t: "battery" }));
  svg.append(bat);

  // Points
  f.nodes.forEach((n, i) => {
    const [sx, sy] = toScreen(n.x, n.y);
    const node = el("g", { class: `node ${n.kind}` + (isSel("node", i) ? " selected" : "") });
    if (n.kind === "glyph") {
      const t = typeOf(n.type);
      const res = glyphResults.get(i);
      const rad = radius(n.size);
      node.append(
        el("circle", { cx: sx, cy: sy, r: rad, fill: detuneColour(res && res.detuneCents) }),
        el("text", { x: sx, y: sy, class: "sym" }, t ? t.symbol : "?"),
        el("text", { x: sx, y: sy - rad - 6, class: "order" }, `#${i + 1} · ${t ? t.note : ""}`),
      );
      if (res && res.detuneCents !== null) {
        node.append(el("text", { x: sx, y: sy + rad + 13, class: "hum" }, `${cents(res.detuneCents)} · infl ${res.influence.toFixed(2)}`));
      }
      if (res && showArrows() && res.pushCents !== null) {
        svg.append(arrow(sx + rad + 9, sy, res.pushCents, Math.abs(res.pushCents) / maxPush, "push",
          pushTip(`Glyph #${i + 1}`, res.pushCents, "size")));
        const d = res.detuneCents;
        svg.append(arrow(sx + rad + 21, sy, d, Math.abs(d) / 100, "detune",
          Math.abs(d) < 0.05 ? `The pitch is on glyph #${i + 1}'s own note`
            : `The pitch is ${cents(d)} ${d > 0 ? "sharp of" : "flat of"} glyph #${i + 1}'s own note`));
      }
    } else if (n.kind === "output") {
      node.append(el("rect", { x: sx - 13, y: sy - 8, width: 26, height: 16, rx: 8 }), el("text", { x: sx, y: sy }, "OUT"));
    } else {
      node.append(el("circle", { cx: sx, cy: sy, r: 6 }));
      node.append(el("title", {}, `Joint #${i + 1}`));
    }
    node.addEventListener("pointerdown", (e) => startDrag(e, { t: "node", i }));
    svg.append(node);
  });
}

// ---------- Interaction ----------

let drag = null;

function startDrag(evt, target) {
  if (state.placing && !evt.shiftKey && target.t !== "line") {
    // Clicking a point while placing: select it, so the next piece joins on to it.
    evt.stopPropagation();
    state.selected = target;
    renderSelected();
    draw();
    return;
  }
  evt.stopPropagation();
  svg.setPointerCapture(evt.pointerId);
  drag = { kind: "item", target, startX: evt.clientX, startY: evt.clientY, moved: false, shift: evt.shiftKey };
}

function endpointOf(sel) {
  if (!sel) return null;
  if (sel.t === "battery") return BATTERY;
  if (sel.t === "node") return sel.i;
  return null;
}

function toggleLine(a, b) {
  if (a === null || b === null || a === b) return;
  const lines = state.formula.lines;
  const k = lines.findIndex((l) => (l.from === a && l.to === b) || (l.from === b && l.to === a));
  if (k >= 0) lines.splice(k, 1);
  else lines.push({ from: a, to: b });
}

svg.addEventListener("pointerdown", (evt) => {
  if (state.placing) {
    const [x, y] = toWorld(evt);
    const p = state.placing;
    const node = p.kind === "glyph"
      ? { kind: "glyph", type: p.type, size: 1, x: snap(x), y: snap(y) }
      : { kind: p.kind, type: null, size: 0, x: snap(x), y: snap(y) };
    state.formula.nodes.push(node);
    const i = state.formula.nodes.length - 1;
    const from = endpointOf(state.selected);
    if (from !== null) state.formula.lines.push({ from, to: i });
    state.selected = { t: "node", i };
    changed();
    return;
  }
  svg.setPointerCapture(evt.pointerId);
  drag = { kind: "pan", startX: evt.clientX, startY: evt.clientY, ox: state.view.ox, oy: state.view.oy, moved: false };
});

svg.addEventListener("pointermove", (evt) => {
  if (!drag) return;
  const dx = evt.clientX - drag.startX, dy = evt.clientY - drag.startY;
  if (Math.hypot(dx, dy) > 3) drag.moved = true;
  if (!drag.moved) return;
  if (drag.kind === "pan") {
    state.view.ox = drag.ox + dx;
    state.view.oy = drag.oy + dy;
    draw();
  } else if (drag.target.t !== "line") {
    const [x, y] = toWorld(evt);
    const item = drag.target.t === "battery" ? state.formula.battery : state.formula.nodes[drag.target.i];
    item.x = snap(x);
    item.y = snap(y);
    state.selected = drag.target;
    changed();
  }
});

svg.addEventListener("pointerup", () => {
  if (drag && !drag.moved) {
    if (drag.kind === "item" && drag.shift && drag.target.t !== "line") {
      toggleLine(endpointOf(state.selected), endpointOf(drag.target));
      state.selected = drag.target;
      changed();
    } else {
      state.selected = drag.kind === "item" ? drag.target : null;
      renderSelected();
      draw();
    }
  }
  drag = null;
});

svg.addEventListener("wheel", (evt) => {
  evt.preventDefault();
  const r = svg.getBoundingClientRect();
  const mx = evt.clientX - r.left, my = evt.clientY - r.top;
  const factor = evt.deltaY < 0 ? 1.15 : 1 / 1.15;
  const scale = Math.min(400, Math.max(10, state.view.scale * factor));
  state.view.ox = mx - ((mx - state.view.ox) * scale) / state.view.scale;
  state.view.oy = my - ((my - state.view.oy) * scale) / state.view.scale;
  state.view.scale = scale;
  draw();
}, { passive: false });

function deleteSelected() {
  const s = state.selected;
  const f = state.formula;
  if (!s) return;
  if (s.t === "line") {
    f.lines.splice(s.i, 1);
  } else if (s.t === "node") {
    f.nodes.splice(s.i, 1);
    f.lines = f.lines
      .filter((l) => l.from !== s.i && l.to !== s.i)
      .map((l) => ({ from: l.from > s.i ? l.from - 1 : l.from, to: l.to > s.i ? l.to - 1 : l.to }));
  } else {
    return;
  }
  state.selected = null;
  changed();
}

document.addEventListener("keydown", (evt) => {
  if (["INPUT", "SELECT", "TEXTAREA"].includes(evt.target.tagName)) return;
  if (evt.key === "Escape") {
    if (state.selected) {
      state.selected = null;
      renderSelected();
      draw();
    } else {
      setPlacing(null);
    }
  }
  if (evt.key === "Delete" || evt.key === "Backspace") deleteSelected();
});

function showArrows() {
  return $("#arrows").checked;
}

function samePlacing(a, b) {
  return a && b && a.kind === b.kind && a.type === b.type;
}

function setPlacing(p) {
  state.placing = samePlacing(state.placing, p) ? null : p;
  svg.classList.toggle("placing", !!state.placing);
  document.querySelectorAll("#glyph-buttons button").forEach((b) =>
    b.classList.toggle("active", !!samePlacing(state.placing, { kind: "glyph", type: b.dataset.id })));
  document.querySelectorAll(".tools button").forEach((b) =>
    b.classList.toggle("active", !!samePlacing(state.placing, { kind: b.dataset.kind, type: undefined })));
}

function fitView() {
  const pts = [state.formula.battery, ...state.formula.nodes];
  const xs = pts.map((p) => p.x), ys = pts.map((p) => p.y);
  const minX = Math.min(...xs) - 1, maxX = Math.max(...xs) + 1, minY = Math.min(...ys) - 1.5, maxY = Math.max(...ys) + 1.5;
  const { width, height } = svg.getBoundingClientRect();
  const scale = Math.min(200, Math.max(10, Math.min(width / (maxX - minX), height / (maxY - minY))));
  state.view = { scale, ox: width / 2 - ((minX + maxX) / 2) * scale, oy: height / 2 - ((minY + maxY) / 2) * scale };
  draw();
}

// ---------- Selected item panel ----------

function field(label, value, onInput, step = 0.25) {
  return { label, value, onInput, step };
}

function renderSelected() {
  const box = $("#selected");
  const f = state.formula;
  const s = state.selected;
  const fields = [];
  let header = "";
  let extra = "";

  if (s && s.t === "battery") {
    header = "<strong>Battery</strong> <span class=\"hint\">its end of the line is held still</span>";
    fields.push(field("x", f.battery.x, (v) => (f.battery.x = v)), field("y", f.battery.y, (v) => (f.battery.y = v)));
  } else if (s && s.t === "node" && f.nodes[s.i]) {
    const n = f.nodes[s.i];
    const kinds = ["glyph", "joint", "output"]
      .map((k) => `<option value="${k}" ${k === n.kind ? "selected" : ""}>${k}</option>`).join("");
    header = `<strong>#${s.i + 1}</strong> <select id="sel-kind">${kinds}</select>`;
    if (n.kind === "glyph") {
      const options = state.glyphTypes
        .map((t) => `<option value="${t.id}" ${t.id === n.type ? "selected" : ""}>${t.symbol} ${t.name} (${t.note})</option>`)
        .join("");
      header += ` <select id="sel-type">${options}</select>`;
      fields.push(field("Size", n.size, (v) => (n.size = Math.max(0.05, v)), 0.1));
    }
    fields.push(field("x", n.x, (v) => (n.x = v)), field("y", n.y, (v) => (n.y = v)));
    const degree = f.lines.filter((l) => l.from === s.i || l.to === s.i).length;
    extra = `<p class="hint">${degree} line${degree === 1 ? "" : "s"}${degree === 1 ? (n.kind === "glyph" ? " · dead end" : " · open end") : ""}</p>
      <div class="row"><button id="sel-delete">Delete</button></div>`;
  } else if (s && s.t === "line" && f.lines[s.i]) {
    const l = f.lines[s.i];
    const a = pointOf(l.from), b = pointOf(l.to);
    header = `<strong>Line ${labelOf(l.from)}→${labelOf(l.to)}</strong>`;
    extra = `<p>Length ${num(Math.hypot(b.x - a.x, b.y - a.y))}</p><div class="row"><button id="sel-delete">Delete</button></div>`;
  } else {
    box.innerHTML = `<h2>Selected</h2><p class="hint">Click a point, a line or the battery.</p>`;
    return;
  }

  box.innerHTML = `<h2>Selected</h2><p>${header}</p><dl class="fields">${fields
    .map((fd, k) => `<dt>${fd.label}</dt><dd><input type="number" step="${fd.step}" data-k="${k}" value="${fd.value}"></dd>`)
    .join("")}</dl>${extra}`;

  box.querySelectorAll("input[data-k]").forEach((input) => {
    input.addEventListener("change", () => {
      const v = parseFloat(input.value);
      if (!Number.isNaN(v)) {
        fields[+input.dataset.k].onInput(v);
        changed(false);
      }
    });
  });
  box.querySelector("#sel-kind")?.addEventListener("change", (e) => {
    const n = f.nodes[s.i];
    n.kind = e.target.value;
    if (n.kind === "glyph") {
      n.type = n.type || state.glyphTypes.find((t) => t.note === "A").id;
      n.size = n.size > 0 ? n.size : 1;
    } else {
      n.type = null;
      n.size = 0;
    }
    changed();
  });
  box.querySelector("#sel-type")?.addEventListener("change", (e) => { f.nodes[s.i].type = e.target.value; changed(); });
  box.querySelector("#sel-delete")?.addEventListener("click", deleteSelected);
}

// ---------- Results panel ----------

function renderResults() {
  const r = state.report;
  const box = $("#results");
  if (!r) {
    box.innerHTML = "<h2>Results</h2>";
    return;
  }
  const head = `<p class="big">${r.silent ? "Silent" : pitch(r.resonanceHz, r.resonanceNote, r.resonanceCentsOff)}</p>`;
  const sounding = r.pieces.filter((p) => !p.silent);
  const chord = sounding.length > 1
    ? `<p>Chord: ${sounding.map((p) => `<span style="color:${pieceColour(p.index)}">${esc(p.note)} ${cents(p.centsOff)}</span>`).join(" · ")}</p>`
    : "";
  const pieces = r.pieces.map((p) => {
    const top = Math.max(1e-12, ...p.candidates.map((c) => c.strength));
    const rows = p.candidates.map((c, k) => `<tr class="${k === 0 ? "chosen" : ""}"><td>${k === 0 ? "★" : ""}</td>
      <td>${num(c.hz, 5)}</td><td>${esc(c.note)} ${cents(c.centsOff)}</td>
      <td><span class="bar" style="width:${(40 * c.strength) / top}px"></span>${c.strength.toFixed(3)}</td><td>${num(c.loudness, 2)}</td></tr>`).join("");
    return `<div class="piece"><h3 style="color:${pieceColour(p.index)}">${pieceName(p.index)}
        <span class="hint">${p.glyphCount} glyph${p.glyphCount === 1 ? "" : "s"} · ${p.outputCount} output${p.outputCount === 1 ? "" : "s"}${p.silent ? "" : " · loudness " + num(p.loudness, 2)}</span></h3>
      ${p.silent ? `<p class="hint">Silent</p>` : `<table class="cands"><thead><tr><th></th><th>Hz</th><th>Note</th>
        <th title="share × hold: the strongest is the one it sounds">Strength</th><th title="drive × share">Loud</th></tr></thead><tbody>${rows}</tbody></table>`}</div>`;
  }).join("");
  const glyphRows = r.glyphs
    .map((g) => `<tr><td>#${g.node + 1} ${esc(g.symbol)} ${esc(g.note)}${g.size !== 1 ? " ×" + num(g.size) : ""}</td>
      <td style="color:${pieceColour(g.piece)}">${g.piece === 0 ? "BAT" : "P" + g.piece}</td>
      <td style="color:${detuneColour(g.detuneCents)}">${cents(g.detuneCents)}</td><td>${g.influence === null ? "–" : g.influence.toFixed(2)}</td>
      <td>${cents(g.pushCents)}</td></tr>`)
    .join("");
  const lineRows = r.lines
    .map((l) => `<tr><td>${labelOf(l.from)}→${labelOf(l.to)}</td><td>${num(l.length)}</td>
      <td style="color:${pieceColour(l.piece)}">${l.piece === 0 ? "BAT" : "P" + l.piece}</td><td>${cents(l.pushCents)}</td></tr>`)
    .join("");
  box.innerHTML = `<h2>Results</h2>${head}${chord}${pieces}
    ${glyphRows ? `<table><thead><tr><th>Glyph</th><th>Piece</th><th title="Piece pitch minus the glyph's own note">Detune</th>
      <th title="Height² in the vibration (highest point of the piece = 1)">Infl.</th>
      <th title="Cents the piece's pitch moves per +100% size">Push</th></tr></thead><tbody>${glyphRows}</tbody></table>` : ""}
    ${lineRows ? `<table class="lines"><thead><tr><th>Line</th><th>Length</th><th>Piece</th>
      <th title="Cents the piece's pitch moves per +100% length">Push</th></tr></thead><tbody>${lineRows}</tbody></table>` : ""}
    <ul class="notes">${r.notes.map((n) => `<li>${esc(n)}</li>`).join("")}</ul>`;
}

// ---------- Simulation ----------

let simTimer = null;
let simSeq = 0;

function changed(redrawPanel = true) {
  draw();
  if (redrawPanel) renderSelected();
  clearTimeout(simTimer);
  simTimer = setTimeout(simulate, 80);
}

async function simulate() {
  const seq = ++simSeq;
  try {
    const report = await api("/api/simulate", { method: "POST", body: JSON.stringify(state.formula) });
    if (seq !== simSeq) return;
    state.report = report;
  } catch (e) {
    if (seq !== simSeq) return;
    state.report = null;
    draw();
    $("#results").innerHTML = `<h2>Results</h2><p class="bad">${esc(e.message)}</p>`;
    return;
  }
  draw();
  renderResults();
}

async function buildPattern(text) {
  try {
    const formula = await api("/api/pattern", { method: "POST", body: JSON.stringify({ pattern: text }) });
    state.formula = { battery: formula.battery, nodes: formula.nodes, lines: formula.lines };
  } catch (e) {
    $("#results").innerHTML = `<h2>Results</h2><p class="bad">${esc(e.message)}</p>`;
    return;
  }
  state.selected = null;
  $("#name").value = text;
  changed();
  fitView();
}

// ---------- Compare ----------

const runnerUp = (r) => {
  const c = r.pieces[0].candidates;
  return c.length > 1 ? c[1].strength / c[0].strength : null;
};

const METRICS = [
  ["Resonance (Hz)", (r) => r.resonanceHz, true],
  ["Note", (r) => r.resonanceNote, false],
  ["Cents off note", (r) => r.resonanceCentsOff, true],
  ["Loudness", (r) => r.pieces[0].loudness, true],
  ["Runner-up strength ÷ best", runnerUp, true],
  ["Chord", (r) => r.pieces.filter((p) => !p.silent).map((p) => `${p.note} ${cents(p.centsOff)}`).join(" · ") || "silent", false],
  ["Pieces sounding", (r) => r.pieces.filter((p) => !p.silent).length, true],
  ["Glyphs", (r) => r.glyphs.length, true],
  ["Total line length", (r) => r.lines.reduce((s, l) => s + l.length, 0), true],
];

async function refreshCompare() {
  try {
    state.saved = await api("/api/formulas");
  } catch (e) {
    $("#compare").innerHTML = `<p class="bad">${esc(e.message)}</p>`;
    return;
  }
  if (!state.saved.some((s) => s.name === state.baseline)) state.baseline = state.saved[0]?.name ?? null;
  renderCompare();
}

function renderCompare() {
  const box = $("#compare");
  if (!state.saved.length) {
    box.innerHTML = `<p class="hint">No saved formulas yet. Name the current formula and press Save.</p>`;
    return;
  }
  const base = state.saved.find((s) => s.name === state.baseline && s.report);
  const head = state.saved
    .map((s) => `<th><label title="Use as baseline"><input type="radio" name="baseline" value="${esc(s.name)}" ${s.name === state.baseline ? "checked" : ""}> ${esc(s.name)}</label><br>
      <button data-load="${esc(s.name)}">Load</button> <button data-delete="${esc(s.name)}">Delete</button></th>`)
    .join("");
  const body = METRICS.map(([label, get, numeric]) => {
    const cells = state.saved.map((s) => {
      if (!s.report) return `<td class="bad" title="${esc(s.error || "")}">error</td>`;
      const v = get(s.report);
      if (!numeric || v === null || v === undefined) return `<td>${v === null || v === undefined ? "–" : esc(v)}</td>`;
      let diff = "";
      const b = base && get(base.report);
      if (base && s !== base && typeof b === "number" && Math.abs(v - b) > 1e-9) {
        const pct = b !== 0 ? ` (${(((v - b) / Math.abs(b)) * 100).toFixed(1)}%)` : "";
        diff = `<span class="diff ${v > b ? "up" : "down"}">${v > b ? "▲" : "▼"}${num(Math.abs(v - b))}${pct}</span>`;
      }
      return `<td>${num(v, 4)}${diff}</td>`;
    }).join("");
    return `<tr><td>${label}</td>${cells}</tr>`;
  }).join("");
  box.innerHTML = `<table><thead><tr><th>Metric</th>${head}</tr></thead><tbody>${body}</tbody></table>`;

  box.querySelectorAll("input[name=baseline]").forEach((r) => r.addEventListener("change", () => { state.baseline = r.value; renderCompare(); }));
  box.querySelectorAll("[data-load]").forEach((b) => b.addEventListener("click", () => {
    const s = state.saved.find((x) => x.name === b.dataset.load);
    state.formula = structuredClone({ battery: s.formula.battery, nodes: s.formula.nodes, lines: s.formula.lines });
    $("#name").value = s.name;
    state.selected = null;
    changed();
    fitView();
  }));
  box.querySelectorAll("[data-delete]").forEach((b) => b.addEventListener("click", async () => {
    if (!confirm(`Delete saved formula "${b.dataset.delete}"?`)) return;
    await api("/api/formulas/" + encodeURIComponent(b.dataset.delete), { method: "DELETE" });
    refreshCompare();
  }));
}

// ---------- Settings ----------

async function loadSettings() {
  state.settings = await api("/api/settings");
  renderSettings();
}

function renderSettings() {
  const rows = state.settings
    .map((s) => `<tr><td><code>${esc(s.key)}</code></td><td><input type="number" step="any" data-key="${esc(s.key)}" value="${s.value}"></td>
      <td>${s.default}</td><td class="desc">${esc(s.description)}</td></tr>`)
    .join("");
  $("#settings").innerHTML = `<p class="hint">Provisional constants. Saving re-runs the current formula and every saved one.</p>
    <div class="row"><button id="settings-save">Save settings</button><button id="settings-defaults">Fill in defaults</button></div>
    <table><thead><tr><th>Setting</th><th>Value</th><th>Default</th><th>What it does</th></tr></thead><tbody>${rows}</tbody></table>`;
  $("#settings-save").addEventListener("click", saveSettings);
  $("#settings-defaults").addEventListener("click", () => {
    state.settings.forEach((s) => { document.querySelector(`#settings input[data-key="${s.key}"]`).value = s.default; });
  });
}

async function saveSettings() {
  const changes = {};
  document.querySelectorAll("#settings input[data-key]").forEach((input) => {
    const v = parseFloat(input.value);
    if (!Number.isNaN(v)) changes[input.dataset.key] = v;
  });
  try {
    state.settings = await api("/api/settings", { method: "PUT", body: JSON.stringify(changes) });
  } catch (e) {
    alert(e.message);
    return;
  }
  renderSettings();
  simulate();
  refreshCompare();
}

// ---------- Header buttons and tabs ----------

$("#save").addEventListener("click", async () => {
  const name = $("#name").value.trim();
  if (!name) { alert("Give the formula a name first."); return; }
  try {
    await api("/api/formulas/" + encodeURIComponent(name), { method: "PUT", body: JSON.stringify(state.formula) });
  } catch (e) {
    alert(e.message);
    return;
  }
  refreshCompare();
});

$("#new").addEventListener("click", () => {
  state.formula = NEW_FORMULA();
  state.selected = { t: "battery" };
  $("#name").value = "";
  changed();
  fitView();
});

$("#build").addEventListener("click", () => buildPattern($("#pattern").value));
$("#pattern").addEventListener("keydown", (e) => {
  if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); buildPattern($("#pattern").value); }
});
document.querySelectorAll(".examples a").forEach((a) => a.addEventListener("click", (e) => {
  e.preventDefault();
  $("#pattern").value = a.dataset.pattern;
  buildPattern(a.dataset.pattern);
}));
document.querySelectorAll(".tools button").forEach((b) => b.addEventListener("click", () => setPlacing({ kind: b.dataset.kind, type: undefined })));

$("#fit").addEventListener("click", fitView);
$("#snap").addEventListener("change", () => draw());
$("#arrows").addEventListener("change", () => draw());
$("#waves").addEventListener("change", () => draw());

document.querySelectorAll(".tab").forEach((tab) => tab.addEventListener("click", () => {
  document.querySelectorAll(".tab").forEach((t) => t.classList.toggle("active", t === tab));
  document.querySelectorAll(".panel").forEach((p) => (p.hidden = p.id !== tab.dataset.tab));
}));

window.addEventListener("resize", draw);

// ---------- Start ----------

(async function start() {
  state.glyphTypes = await api("/api/glyphs");
  $("#glyph-buttons").innerHTML = state.glyphTypes
    .map((t) => `<button data-id="${t.id}" title="${esc(t.name)}"><span class="sym">${esc(t.symbol)}</span><span class="note">${esc(t.name)} · ${esc(t.note)}</span></button>`)
    .join("");
  document.querySelectorAll("#glyph-buttons button").forEach((b) => b.addEventListener("click", () => setPlacing({ kind: "glyph", type: b.dataset.id })));
  refreshCompare();
  loadSettings();
  await buildPattern($("#pattern").value);
})();
