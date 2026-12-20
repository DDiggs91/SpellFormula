"use strict";

// ---------- State ----------

const NEW_FORMULA = () => ({
  battery: { x: 0, y: 0, capacity: 100000, outputRate: 10, leakRate: 0 },
  glyphs: [],
});

const state = {
  formula: NEW_FORMULA(),
  glyphTypes: [],
  report: null,
  selected: null,        // null, "battery", or a glyph index
  placing: null,         // glyph type id while placing
  view: { scale: 60, ox: 120, oy: 220 },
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

function duration(seconds) {
  if (seconds === null || seconds === undefined) return "never";
  if (seconds < 60) return seconds.toFixed(1) + " s";
  if (seconds < 3600) return (seconds / 60).toFixed(1) + " min";
  if (seconds < 86400 * 2) return (seconds / 3600).toFixed(2) + " h";
  return (seconds / 86400).toFixed(1) + " days";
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

// ---------- Coordinates ----------

const toScreen = (x, y) => [x * state.view.scale + state.view.ox, y * state.view.scale + state.view.oy];

function toWorld(evt) {
  const r = svg.getBoundingClientRect();
  return [(evt.clientX - r.left - state.view.ox) / state.view.scale, (evt.clientY - r.top - state.view.oy) / state.view.scale];
}

function radius(size) {
  return Math.max(10, 16 * Math.sqrt(size));
}

// ---------- Drawing the sheet ----------

function dissonanceColour(d) {
  if (d === null || d === undefined) return "#9a968b";
  const hue = 130 * (1 - Math.min(1, d));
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

function pushTip(what, p) {
  if (Math.abs(p) < 0.05) return `${what} has no effect on the resonance`;
  return `${what} pushes the resonance ${p > 0 ? "up" : "down"}: ${cents(p)} per +100% strength (linear estimate)`;
}

function draw() {
  svg.replaceChildren();
  const { width, height } = svg.getBoundingClientRect();
  const { scale, ox, oy } = state.view;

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

  // Chain lines, thickness by flow
  const f = state.formula;
  const points = [f.battery, ...f.glyphs];
  const lines = state.report ? state.report.lines : [];
  const maxFlow = Math.max(1e-9, ...lines.map((l) => l.flowIn));
  const pushes = state.report ? [...state.report.glyphs, ...lines].map((x) => Math.abs(x.pushCents ?? 0)) : [];
  const maxPush = Math.max(1e-9, ...pushes);
  for (let i = 1; i < points.length; i++) {
    const [ax, ay] = toScreen(points[i - 1].x, points[i - 1].y);
    const [bx, by] = toScreen(points[i].x, points[i].y);
    const line = lines[i - 1];
    const w = line ? 1.5 + 6 * (line.flowIn / maxFlow) : 2;
    svg.append(el("line", { x1: ax, y1: ay, x2: bx, y2: by, class: "chain", "stroke-width": w }));
    if (line) {
      svg.append(el("text", { x: (ax + bx) / 2 + 6, y: (ay + by) / 2 - 6, class: "flow-label" }, num(line.flowIn) + "/s"));
      if (showArrows() && i > 1 && line.pushCents !== null && line.pushCents !== undefined) {
        svg.append(arrow((ax + bx) / 2, (ay + by) / 2 + 20, line.pushCents, Math.abs(line.pushCents) / maxPush,
          "push", pushTip(`Line #${i - 1}→#${i}`, line.pushCents)));
      }
    }
  }

  // Battery
  const [bx, by] = toScreen(f.battery.x, f.battery.y);
  const bat = el("g", { class: "battery" + (state.selected === "battery" ? " selected" : "") });
  bat.append(el("rect", { x: bx - 18, y: by - 12, width: 36, height: 24, rx: 4 }), el("text", { x: bx, y: by }, "BAT"));
  bat.addEventListener("pointerdown", (e) => startDrag(e, "battery"));
  svg.append(bat);

  // Glyphs
  f.glyphs.forEach((g, i) => {
    const t = typeOf(g.type);
    const result = state.report && state.report.glyphs[i];
    const [sx, sy] = toScreen(g.x, g.y);
    const r = radius(g.size);
    const node = el("g", { class: "glyph" + (state.selected === i ? " selected" : "") });
    node.append(
      el("circle", { cx: sx, cy: sy, r, fill: dissonanceColour(result && result.dissonance) }),
      el("text", { x: sx, y: sy, class: "sym" }, t ? t.symbol : "?"),
      el("text", { x: sx, y: sy - r - 6, class: "order" }, `#${i + 1} · ${t ? t.note : ""}`),
    );
    if (result && result.humNote) {
      node.append(el("text", { x: sx, y: sy + r + 13, class: "hum" }, `${result.humNote} ${cents(result.humCentsOff)}`));
    }
    node.addEventListener("pointerdown", (e) => startDrag(e, i));
    svg.append(node);
    if (showArrows() && result && result.pushCents !== null && result.pushCents !== undefined) {
      svg.append(arrow(sx + r + 9, sy, result.pushCents, Math.abs(result.pushCents) / maxPush, "push",
        pushTip(`Glyph #${i + 1}`, result.pushCents)));
      const d = result.detuneCents;
      svg.append(arrow(sx + r + 21, sy, d, Math.abs(d) / 100, "detune",
        Math.abs(d) < 0.05 ? `Glyph #${i + 1}'s hum is on its own note`
          : `Glyph #${i + 1}'s hum is ${cents(d)} ${d > 0 ? "sharp of" : "flat of"} its own note`));
    }
  });
}

// ---------- Interaction ----------

let drag = null;

function startDrag(evt, target) {
  if (state.placing) return;
  evt.stopPropagation();
  svg.setPointerCapture(evt.pointerId);
  drag = { kind: "item", target, startX: evt.clientX, startY: evt.clientY, moved: false };
}

svg.addEventListener("pointerdown", (evt) => {
  if (state.placing) {
    const [x, y] = toWorld(evt);
    state.formula.glyphs.push({ type: state.placing, x: snap(x), y: snap(y), size: 1 });
    state.selected = state.formula.glyphs.length - 1;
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
  } else {
    const [x, y] = toWorld(evt);
    const item = drag.target === "battery" ? state.formula.battery : state.formula.glyphs[drag.target];
    item.x = snap(x);
    item.y = snap(y);
    state.selected = drag.target;
    changed();
  }
});

svg.addEventListener("pointerup", () => {
  if (drag && !drag.moved) {
    state.selected = drag.kind === "item" ? drag.target : null;
    renderSelected();
    draw();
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

document.addEventListener("keydown", (evt) => {
  if (evt.target.tagName === "INPUT" || evt.target.tagName === "SELECT") return;
  if (evt.key === "Escape") setPlacing(null);
  if ((evt.key === "Delete" || evt.key === "Backspace") && Number.isInteger(state.selected)) {
    state.formula.glyphs.splice(state.selected, 1);
    state.selected = null;
    changed();
  }
});

function showArrows() {
  return $("#arrows").checked;
}

function setPlacing(id) {
  state.placing = state.placing === id ? null : id;
  svg.classList.toggle("placing", !!state.placing);
  document.querySelectorAll("#glyph-buttons button").forEach((b) => b.classList.toggle("active", b.dataset.id === state.placing));
}

function fitView() {
  const pts = [state.formula.battery, ...state.formula.glyphs];
  const xs = pts.map((p) => p.x), ys = pts.map((p) => p.y);
  const minX = Math.min(...xs) - 1, maxX = Math.max(...xs) + 1, minY = Math.min(...ys) - 1, maxY = Math.max(...ys) + 1;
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
  let fields = [];
  let header = "";
  let extra = "";

  if (state.selected === "battery") {
    header = "<strong>Battery</strong>";
    const b = f.battery;
    fields = [
      field("x", b.x, (v) => (b.x = v)),
      field("y", b.y, (v) => (b.y = v)),
      field("Capacity", b.capacity, (v) => (b.capacity = v), 1),
      field("Output rate /s", b.outputRate, (v) => (b.outputRate = v), 0.1),
      field("Leak rate /s", b.leakRate, (v) => (b.leakRate = v), 0.00001),
    ];
  } else if (Number.isInteger(state.selected) && f.glyphs[state.selected]) {
    const i = state.selected;
    const g = f.glyphs[i];
    const options = state.glyphTypes
      .map((t) => `<option value="${t.id}" ${t.id === g.type ? "selected" : ""}>${t.symbol} ${t.name} (${t.note})</option>`)
      .join("");
    header = `<strong>Glyph #${i + 1}</strong> <select id="sel-type">${options}</select>`;
    fields = [
      field("x", g.x, (v) => (g.x = v)),
      field("y", g.y, (v) => (g.y = v)),
      field("Size", g.size, (v) => (g.size = Math.max(0.05, v)), 0.1),
    ];
    extra = `<div class="row">
      <button id="sel-up" ${i === 0 ? "disabled" : ""}>Earlier in chain</button>
      <button id="sel-down" ${i === f.glyphs.length - 1 ? "disabled" : ""}>Later in chain</button>
      <button id="sel-delete">Delete</button></div>`;
  } else {
    box.innerHTML = `<h2>Selected</h2><p class="hint">Click a glyph or the battery.</p>`;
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
  const type = box.querySelector("#sel-type");
  if (type) type.addEventListener("change", () => { f.glyphs[state.selected].type = type.value; changed(); });
  const move = (delta) => {
    const i = state.selected, j = i + delta;
    [f.glyphs[i], f.glyphs[j]] = [f.glyphs[j], f.glyphs[i]];
    state.selected = j;
    changed();
  };
  box.querySelector("#sel-up")?.addEventListener("click", () => move(-1));
  box.querySelector("#sel-down")?.addEventListener("click", () => move(1));
  box.querySelector("#sel-delete")?.addEventListener("click", () => {
    f.glyphs.splice(state.selected, 1);
    state.selected = null;
    changed();
  });
}

// ---------- Results panel ----------

function renderResults() {
  const r = state.report;
  const box = $("#results");
  if (!r) {
    box.innerHTML = "<h2>Results</h2>";
    return;
  }
  const head = r.silent
    ? `<p class="big">Silent</p>`
    : `<p class="big">${num(r.resonanceHz, 5)} Hz · ${esc(r.resonanceNote)} ${cents(r.resonanceCentsOff)}</p>`;
  const rows = [
    ["Tension", r.tension === null ? "–" : r.tension.toFixed(1) + "¢"],
    ["Mana drawn", num(r.supply) + " /s"],
    ["Chain needs", num(r.demand) + " /s"],
    ["Glyph work", num(r.glyphWork) + " /s"],
    ["Line loss", num(r.lineLoss) + " /s"],
    ["Left at chain end", num(r.leftover) + " /s"],
    ["Battery leak", num(r.leak) + " /s"],
    ["Battery lasts", duration(r.batteryLifeSeconds)],
    ["Pattern lasts", duration(r.patternLifeSeconds)],
    ["Runs for", duration(r.runSeconds)],
    ["Mana over run", num(r.manaOverRun)],
    ["Conservation", r.conservationOk ? `<span class="ok">balanced</span>` : `<span class="bad">off by ${num(r.conservationError)}</span>`],
  ];
  const glyphRows = r.glyphs
    .map((g) => `<tr><td>#${g.index + 1} ${esc(g.symbol)} ${esc(g.note)}</td><td>${g.humNote ? esc(g.humNote) + " " + cents(g.humCentsOff) : "–"}</td>
      <td>${cents(g.detuneCents)}</td><td style="color:${dissonanceColour(g.dissonance)}">${g.dissonance === null ? "–" : g.dissonance.toFixed(2)}</td>
      <td>${cents(g.pushCents)}</td><td>${num(g.manaIn)}</td><td>${num(g.wearRate)}</td><td>${duration(g.lifeSeconds)}</td></tr>`)
    .join("");
  const lineRows = r.lines
    .map((l) => `<tr><td>${l.from < 0 ? "BAT" : "#" + (l.from + 1)}→#${l.to + 1}</td><td>${num(l.length)}</td>
      <td>${num(l.flowIn)}</td><td>${num(l.coupling)}</td><td>${l.from < 0 ? "–" : cents(l.pushCents)}</td></tr>`)
    .join("");
  box.innerHTML = `<h2>Results</h2>${head}
    <dl class="fields">${rows.map(([k, v]) => `<dt>${k}</dt><dd>${v}</dd>`).join("")}</dl>
    <table><thead><tr><th>Glyph</th><th>Hum</th><th>Detune</th><th>Diss.</th><th title="Cents the resonance moves per +100% strength">Push</th><th>Mana in</th><th>Wear/s</th><th>Lasts</th></tr></thead>
    <tbody>${glyphRows}</tbody></table>
    <table class="lines"><thead><tr><th>Line</th><th>Length</th><th>Flow in</th><th>Coupling</th><th title="Cents the resonance moves per +100% strength">Push</th></tr></thead>
    <tbody>${lineRows}</tbody></table>
    <ul class="notes">${r.notes.map((n) => `<li>${esc(n)}</li>`).join("")}</ul>`;
}

// ---------- Simulation ----------

let simTimer = null;
let simSeq = 0;

function changed(redrawPanel = true) {
  draw();
  if (redrawPanel) renderSelected();
  clearTimeout(simTimer);
  simTimer = setTimeout(simulate, 60);
}

async function simulate() {
  const seq = ++simSeq;
  try {
    const report = await api("/api/simulate", { method: "POST", body: JSON.stringify(state.formula) });
    if (seq !== simSeq) return;
    state.report = report;
  } catch (e) {
    state.report = null;
    $("#results").innerHTML = `<h2>Results</h2><p class="bad">${esc(e.message)}</p>`;
    draw();
    return;
  }
  draw();
  renderResults();
}

// ---------- Compare ----------

const METRICS = [
  ["Resonance (Hz)", (r) => r.resonanceHz, true],
  ["Note", (r) => r.resonanceNote, false],
  ["Cents off note", (r) => r.resonanceCentsOff, true],
  ["Tension (¢)", (r) => r.tension, true],
  ["Glyphs", (r) => r.glyphs.length, true],
  ["Mana drawn /s", (r) => r.supply, true],
  ["Glyph work /s", (r) => r.glyphWork, true],
  ["Line loss /s", (r) => r.lineLoss, true],
  ["Worst dissonance", (r) => Math.max(0, ...r.glyphs.map((g) => g.dissonance ?? 0)), true],
  ["Battery lasts (h)", (r) => (r.batteryLifeSeconds === null ? null : r.batteryLifeSeconds / 3600), true],
  ["Pattern lasts (h)", (r) => (r.patternLifeSeconds === null ? null : r.patternLifeSeconds / 3600), true],
  ["Runs for (h)", (r) => (r.runSeconds === null ? null : r.runSeconds / 3600), true],
  ["Mana over run", (r) => r.manaOverRun, true],
  ["Conservation", (r) => (r.conservationOk ? "balanced" : "OFF"), false],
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
  const base = state.saved.find((s) => s.name === state.baseline);
  const head = state.saved
    .map((s) => `<th><label title="Use as baseline"><input type="radio" name="baseline" value="${esc(s.name)}" ${s.name === state.baseline ? "checked" : ""}> ${esc(s.name)}</label><br>
      <button data-load="${esc(s.name)}">Load</button> <button data-delete="${esc(s.name)}">Delete</button></th>`)
    .join("");
  const body = METRICS.map(([label, get, numeric]) => {
    const cells = state.saved.map((s) => {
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
    state.formula = structuredClone({ battery: s.formula.battery, glyphs: s.formula.glyphs });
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
  state.selected = null;
  $("#name").value = "";
  changed();
  fitView();
});

$("#fit").addEventListener("click", fitView);
$("#snap").addEventListener("change", () => draw());
$("#arrows").addEventListener("change", () => draw());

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
  document.querySelectorAll("#glyph-buttons button").forEach((b) => b.addEventListener("click", () => setPlacing(b.dataset.id)));
  draw();
  simulate();
  refreshCompare();
  loadSettings();
})();
