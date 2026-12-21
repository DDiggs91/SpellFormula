// The 3D view: the formula carved on its objects, seen in perspective and orbited with the mouse,
// where pieces are placed on surfaces and points dragged along them as on the sheet.
// Three.js draws it; this module is loaded only when the view is first picked (see sheet/mode.ts).
//
// The board is drawn mirrored in y (x, -y, z), so that seen from above it looks exactly like the
// top-down sheet, where y grows down the screen.

import * as THREE from "../../vendor/three/three.module.js";
import { OrbitControls } from "../../vendor/three/OrbitControls.js";
import { checked } from "../dom.js";
import { detuneColour, pieceClass } from "../format.js";
import { nodeById } from "../formula.js";
import { axes, facesOf, lineLength, linePoints, objectById, vec, type Vec } from "../geometry.js";
import { clickItem, clickSpace, moveNode, pressItem } from "../sheet/interaction.js";
import { snap } from "../sheet/view.js";
import { dragSpot, hitObject, spotUnder, type Ray } from "./hits.js";
import { glyphInfo, isSelectedLine, isSelectedNode, type Selection, state } from "../state.js";
import type { FormulaLine, FormulaNode, FormulaObject, GlyphResult } from "../types.js";

/** How far (board units) a wave's highest point moves off its line. */
const WAVE_HEIGHT = 0.25;
/** How often the wave swings, per second (for the eye, not the real pitch). */
const WAVE_SWING = 0.7;
/** The inlaid line's radius, and the carved channel's. */
const INLAY = 0.045;
const CHANNEL = 0.08;
const STONE = "#d8ccb0";
const ACCENT = "#3b5bdb";

/** A point of the board, in the scene's mirrored frame. */
const w = (p: Vec): THREE.Vector3 => new THREE.Vector3(p[0], -p[1], p[2]);
const unit = (v: Vec): Vec => {
  const n = Math.hypot(...v) || 1;
  return [v[0] / n, v[1] / n, v[2] / n];
};

// ---------------------------------------------------------------- surfaces

/** The outward normal of o at p, averaged over the given faces (an edge point has two). */
function normalAt(o: FormulaObject, p: Vec, faces: string[]): Vec {
  const c = vec(o.position), d: Vec = [p[0] - c[0], p[1] - c[1], p[2] - c[2]];
  if (o.shape === "sphere") return unit(d);
  const sum: Vec = [0, 0, 0];
  for (const f of faces) {
    const n: Vec = [0, 0, 0];
    if (o.shape === "cylinder") {
      const [a, i, j] = axes(o);
      if (f === "side") {
        n[i] = d[i]!;
        n[j] = d[j]!;
      } else {
        n[a] = f === "end+" ? 1 : -1;
      }
    } else {
      n["xyz".indexOf(f[1]!)] = f[0] === "+" ? 1 : -1;
    }
    const u = unit(n);
    for (let k = 0; k < 3; k++) sum[k]! += u[k]!;
  }
  return faces.length ? unit(sum) : [0, 0, 1];
}

/** The object a node sits on, if it exists. */
function objectOf(n: FormulaNode): FormulaObject | undefined {
  return objectById(state.formula, n.on);
}

/** Which way is "out" at a node: off its surface, or up off the sheet. */
function nodeNormal(n: FormulaNode): Vec {
  const o = objectOf(n), p = vec(n.position);
  return o ? normalAt(o, p, facesOf(o, p)) : [0, 0, 1];
}

/** For each sample of a line, which way is "out": off the surface it lies on, or up (across the line). */
function lineNormals(line: FormulaLine, pts: Vec[]): Vec[] {
  const f = state.formula, a = nodeById(f, line.from), b = nodeById(f, line.to);
  const o = a && b && a.on !== undefined && a.on === b.on ? objectOf(a) : undefined;
  if (o && a && b) {
    const fb = facesOf(o, vec(b.position)), common = facesOf(o, vec(a.position)).filter((x) => fb.includes(x));
    if (common.length) return pts.map((p) => normalAt(o, p, common));
  }
  // Off any one surface: up, or across the line if it runs straight up.
  const first = pts[0], last = pts[pts.length - 1];
  const t = first && last ? unit([last[0] - first[0], last[1] - first[1], last[2] - first[2]]) : [1, 0, 0] as Vec;
  const up: Vec = Math.abs(t[2]) > 0.95 ? [1, 0, 0] : [0, 0, 1];
  const along = up[0] * t[0] + up[1] * t[1] + up[2] * t[2];
  const n = unit([up[0] - along * t[0], up[1] - along * t[1], up[2] - along * t[2]]);
  return pts.map(() => n);
}

/**
 * The directions a line's wave swings along: off its own surface, turning near each end to its end
 * point's own direction. A point on an edge (a cube's edge, a staff's rim) is on two faces, so lines
 * meeting there would otherwise swing two different ways and come apart at the point.
 */
function waveNormals(line: FormulaLine, pts: Vec[]): Vec[] {
  const f = state.formula, a = nodeById(f, line.from), b = nodeById(f, line.to);
  const own = lineNormals(line, pts);
  if (!a || !b || pts.length < 2) return own;
  const na = nodeNormal(a), nb = nodeNormal(b);
  const length = lineLength(f, line), blend = Math.min(0.4, length / 2);
  return own.map((n, k) => {
    const along = (k / (pts.length - 1)) * length;
    const sa = blend > 0 ? Math.max(0, 1 - along / blend) : 0, sb = blend > 0 ? Math.max(0, 1 - (length - along) / blend) : 0;
    const keep = Math.max(0, 1 - sa - sb);
    return unit([n[0] * keep + na[0] * sa + nb[0] * sb, n[1] * keep + na[1] * sa + nb[1] * sb, n[2] * keep + na[2] * sa + nb[2] * sb]);
  });
}

// ---------------------------------------------------------------- materials and labels

const pieceColours = new Map<number, string>();

/** A piece's colour, read from the page's styles (.piece-N sets --piece). */
function pieceColour(piece: number | undefined): string {
  if (piece === undefined) return "#8a8577";
  const known = pieceColours.get(piece);
  if (known) return known;
  const probe = document.createElement("span");
  probe.className = pieceClass(piece);
  document.body.append(probe);
  const colour = getComputedStyle(probe).getPropertyValue("--piece").trim() || "#8a8577";
  probe.remove();
  pieceColours.set(piece, colour);
  return colour;
}

/** A square texture: a disc or plate of colour bg with text on it. */
function face(text: string, bg: string, ink: string, font: number, round: boolean): THREE.CanvasTexture {
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 128;
  const ctx = canvas.getContext("2d");
  if (ctx) {
    ctx.fillStyle = bg;
    if (round) {
      ctx.beginPath();
      ctx.arc(64, 64, 64, 0, 2 * Math.PI);
      ctx.fill();
    } else {
      ctx.fillRect(0, 0, 128, 128);
    }
    ctx.fillStyle = ink;
    ctx.font = `600 ${font}px system-ui, sans-serif`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(text, 64, 68);
  }
  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  return texture;
}

/** A label that always faces the camera, height board units tall. */
function label(text: string, height: number): THREE.Sprite {
  const canvas = document.createElement("canvas");
  const px = 48;
  canvas.height = px + 16;
  canvas.width = Math.max(64, Math.ceil(text.length * px * 0.62) + 16);
  const ctx = canvas.getContext("2d");
  if (ctx) {
    ctx.font = `${px}px system-ui, sans-serif`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.lineWidth = 8;
    ctx.strokeStyle = "rgba(251, 250, 247, 0.9)";
    ctx.strokeText(text, canvas.width / 2, canvas.height / 2);
    ctx.fillStyle = "#4a4740";
    ctx.fillText(text, canvas.width / 2, canvas.height / 2);
  }
  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  const sprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: texture, depthTest: false, transparent: true }));
  sprite.scale.set((height * canvas.width) / canvas.height, height, 1);
  sprite.renderOrder = 10;
  sprite.raycast = () => {};
  return sprite;
}

function standard(colour: THREE.ColorRepresentation, selected: boolean, extra: THREE.MeshStandardMaterialParameters = {}):
  THREE.MeshStandardMaterial {
  return new THREE.MeshStandardMaterial({
    color: colour, roughness: 0.6, metalness: 0.1,
    emissive: selected ? ACCENT : "#000000", emissiveIntensity: selected ? 0.55 : 0, ...extra,
  });
}

// ---------------------------------------------------------------- the board

function objectMesh(o: FormulaObject): THREE.Object3D {
  const stone = new THREE.MeshStandardMaterial({ color: STONE, roughness: 0.95, metalness: 0 });
  const group = new THREE.Group();
  group.position.copy(w(vec(o.position)));
  if (o.shape === "box") {
    const geometry = new THREE.BoxGeometry(o.width, o.height, o.depth);
    group.add(new THREE.Mesh(geometry, stone),
      new THREE.LineSegments(new THREE.EdgesGeometry(geometry), new THREE.LineBasicMaterial({ color: "#9c8f70" })));
  } else if (o.shape === "sphere") {
    group.add(new THREE.Mesh(new THREE.SphereGeometry(o.radius, 64, 48), stone));
  } else {
    const mesh = new THREE.Mesh(new THREE.CylinderGeometry(o.radius, o.radius, o.length, 96, 1), stone);
    // Three's cylinder runs along y; the board's y is mirrored, which a cylinder doesn't notice.
    if (o.axis === "x") mesh.rotation.z = Math.PI / 2;
    if (o.axis === "z") mesh.rotation.x = Math.PI / 2;
    const rims = new THREE.LineSegments(new THREE.EdgesGeometry(mesh.geometry, 30),
      new THREE.LineBasicMaterial({ color: "#9c8f70" }));
    rims.rotation.copy(mesh.rotation);
    group.add(mesh, rims);
  }
  group.traverse((x) => { x.raycast = () => {}; });   // clicks go through objects to the formula
  return group;
}

/** A tube through points (scene frame). */
function tube(points: THREE.Vector3[], radius: number, material: THREE.Material): THREE.Mesh {
  const path = points.length > 1 ? points : [points[0] ?? new THREE.Vector3(), points[0] ?? new THREE.Vector3()];
  const curve = new THREE.CatmullRomCurve3(path, false, "centripetal");
  return new THREE.Mesh(new THREE.TubeGeometry(curve, Math.max(2, path.length * 2), radius, 10, false), material);
}

/** A wave drawn over a line, moved each frame by the animation (see animate). */
interface Wave {
  line: THREE.Line;
  base: Float32Array;
  out: Float32Array;
  height: Float32Array;
}

function lineMeshes(group: THREE.Group, waves: Wave[], line: FormulaLine, index: number): void {
  const f = state.formula, res = state.report?.lines.length === f.lines.length ? state.report.lines[index] : undefined;
  const a = nodeById(f, line.from), b = nodeById(f, line.to);
  if (!a || !b) return;
  const pts = linePoints(f, line);
  const normals = lineNormals(line, pts);
  const onObject = a.on !== undefined && a.on === b.on && objectOf(a) !== undefined;
  const selected = isSelectedLine(index);
  const colour = pieceColour(res?.piece);
  // On an object the line is inlaid: sunk a little into the stone, in a dark carved channel.
  const sunk = (depth: number): THREE.Vector3[] => pts.map((p, k) => {
    const n = normals[k] ?? [0, 0, 1];
    return w([p[0] - n[0] * depth, p[1] - n[1] * depth, p[2] - n[2] * depth]);
  });
  const inlay = tube(onObject ? sunk(INLAY / 3) : sunk(0), selected ? INLAY * 1.8 : INLAY,
    standard(colour, selected, { roughness: 0.35, metalness: 0.45 }));
  inlay.userData.select = { t: "line", index } satisfies Selection;
  group.add(inlay);
  if (onObject) {
    const channel = tube(sunk(CHANNEL * 0.75), CHANNEL, new THREE.MeshStandardMaterial({ color: "#6f6550", roughness: 1 }));
    channel.raycast = () => {};
    group.add(channel);
  }
  if (res && res.wave.length > 1) {
    const samples = linePoints(f, line, res.wave.length - 1), outs = waveNormals(line, samples);
    const base = new Float32Array(samples.length * 3), out = new Float32Array(samples.length * 3);
    const height = new Float32Array(samples.length);
    samples.forEach((p, k) => {
      const v = w(p), n = w(outs[k] ?? [0, 0, 1]);
      base.set([v.x, v.y, v.z], k * 3);
      out.set([n.x, n.y, n.z], k * 3);
      height[k] = res.wave[k] ?? 0;
    });
    const geometry = new THREE.BufferGeometry();
    geometry.setAttribute("position", new THREE.BufferAttribute(base.slice(), 3));
    const wave = new THREE.Line(geometry, new THREE.LineBasicMaterial({ color: colour }));
    wave.raycast = () => {};
    group.add(wave);
    waves.push({ line: wave, base, out, height });
  }
}

/** Turns a mesh built along +y to stand out of the surface along n, at p. */
function standOn(mesh: THREE.Object3D, p: Vec, n: Vec, lift: number): void {
  const nw = w(n);
  mesh.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), nw);
  mesh.position.copy(w(p)).addScaledVector(nw, lift);
}

function nodeMesh(n: FormulaNode, res: GlyphResult | undefined): THREE.Object3D {
  const selected = isSelectedNode(n.id), p = vec(n.position), normal = nodeNormal(n);
  const group = new THREE.Group();
  const select = { t: "node", id: n.id } satisfies Selection;
  let top: THREE.Object3D;
  switch (n.kind) {
    case "glyph": {
      const info = glyphInfo(n.glyph), r = Math.max(10, 14 * Math.sqrt(n.size)) / 60, colour = detuneColour(res?.detuneCents);
      const side = standard(colour, selected);
      const disc = new THREE.Mesh(new THREE.CylinderGeometry(r, r, 0.08, 48),
        [side, standard("#ffffff", selected, { map: face(info?.symbol ?? "?", colour, "#ffffff", 84, true) }), side]);
      standOn(disc, p, normal, 0.04);
      group.add(disc);
      if (n.tuner) {
        const ring = new THREE.Mesh(new THREE.TorusGeometry(r + 0.07, 0.02, 8, 48), standard("#7048e8", selected));
        ring.rotation.x = Math.PI / 2;   // the torus lies across its own z; the disc stands along y
        disc.add(ring);
      }
      top = label(`${n.id} · ${info?.note ?? ""}${n.tuner ? n.tuner.octave : ""}`, 0.22);
      top.position.copy(w(p)).addScaledVector(w(normal), 0.12).add(new THREE.Vector3(0, 0, r + 0.2));
      group.add(top);
      break;
    }
    case "battery": {
      const body = standard("#ffe066", selected);
      const block = new THREE.Mesh(new THREE.BoxGeometry(0.6, 0.22, 0.4),
        [body, body, standard("#ffffff", selected, { map: face("BAT", "#ffe066", "#23221f", 44, false) }), body, body, body]);
      standOn(block, p, normal, 0.11);
      group.add(block);
      if (state.formula.nodes.filter((o) => o.kind === "battery").length > 1) {
        top = label(n.id, 0.2);
        top.position.copy(w(p)).add(new THREE.Vector3(0, 0, 0.45));
        group.add(top);
      }
      break;
    }
    case "output": {
      const body = standard("#ffffff", selected);
      const disc = new THREE.Mesh(new THREE.CylinderGeometry(0.2, 0.2, 0.06, 32),
        [standard("#23221f", selected), standard("#ffffff", selected, { map: face("OUT", "#ffffff", "#23221f", 40, true) }), body]);
      standOn(disc, p, normal, 0.03);
      group.add(disc);
      break;
    }
    case "joint": {
      const bead = new THREE.Mesh(new THREE.SphereGeometry(selected ? 0.1 : 0.07, 16, 12), standard("#23221f", selected));
      bead.position.copy(w(p));
      group.add(bead);
      break;
    }
  }
  group.traverse((x) => { x.userData.select = select; });
  return group;
}

/** A faint grid on the sheet (z = 0), under everything. */
function grid(content: THREE.Box3): THREE.Object3D {
  const size = content.isEmpty() ? 10 : Math.ceil(Math.max(content.max.x - content.min.x, content.max.y - content.min.y)) + 6;
  const g = new THREE.GridHelper(size, size, "#cfcbbf", "#e4e1d8");
  g.rotation.x = Math.PI / 2;
  const c = content.isEmpty() ? new THREE.Vector3() : content.getCenter(new THREE.Vector3());
  g.position.set(Math.round(c.x), Math.round(c.y), Math.min(0, content.isEmpty() ? 0 : content.min.z) - 0.001);
  g.raycast = () => {};
  return g;
}

/** Everything the view draws for the current formula and report, and its waves. */
export function buildBoard(): { board: THREE.Group; waves: Wave[] } {
  const f = state.formula, board = new THREE.Group(), waves: Wave[] = [];
  for (const o of f.objects ?? []) board.add(objectMesh(o));
  f.lines.forEach((line, i) => lineMeshes(board, waves, line, i));
  const glyphs = new Map((state.report?.glyphs ?? []).map((g) => [g.node, g]));
  for (const n of f.nodes) board.add(nodeMesh(n, glyphs.get(n.id)));
  board.add(grid(new THREE.Box3().setFromObject(board)));
  return { board, waves };
}

// ---------------------------------------------------------------- the view

interface View {
  renderer: THREE.WebGLRenderer;
  scene: THREE.Scene;
  camera: THREE.PerspectiveCamera;
  controls: OrbitControls;
  board: THREE.Group | null;
  waves: Wave[];
  running: boolean;
}

let view: View | null = null;

function dispose(root: THREE.Object3D): void {
  root.traverse((x) => {
    if (x instanceof THREE.Mesh || x instanceof THREE.Line || x instanceof THREE.Sprite) {
      x.geometry.dispose();
      for (const m of Array.isArray(x.material) ? x.material : [x.material]) {
        (m as THREE.Material & { map?: THREE.Texture | null }).map?.dispose();
        m.dispose();
      }
    }
  });
}

/** The ray from the eye through the pointer, in the scene's frame and in the board's. */
function rays(v: View, evt: PointerEvent): { scene: THREE.Raycaster; board: Ray } {
  const r = v.renderer.domElement.getBoundingClientRect();
  const ray = new THREE.Raycaster();
  ray.setFromCamera(new THREE.Vector2(((evt.clientX - r.left) / r.width) * 2 - 1, -((evt.clientY - r.top) / r.height) * 2 + 1),
    v.camera);
  const o = ray.ray.origin, d = ray.ray.direction;
  return { scene: ray, board: { origin: [o.x, -o.y, o.z], dir: [d.x, -d.y, d.z] } };
}

/** What the scene object under the pointer selects, if anything: nothing hidden behind an object counts. */
function pick(v: View, evt: PointerEvent): Selection {
  const { scene, board } = rays(v, evt);
  let wall = Infinity;
  for (const o of state.formula.objects ?? []) wall = Math.min(wall, hitObject(board, o) ?? Infinity);
  for (const hit of scene.intersectObjects(v.board ? [v.board] : [], true)) {
    if (hit.distance > wall + 0.15) break;   // pieces stand a little off their surface
    const sel = hit.object.userData.select as Selection | undefined;
    if (sel) return sel;
  }
  return null;
}

/**
 * The mouse in the 3D view works like on the sheet: a click on a surface (or the sheet under the
 * objects) places the current piece, a click on a point selects it (or uses the Connect or Tuner tool
 * on it), and dragging a point slides it along its surface, or level, if it is not on an object.
 * Dragging anywhere else orbits; right-drag pans, the wheel zooms.
 */
function listen(v: View, container: HTMLElement): void {
  type Press = { x: number; y: number; shift: boolean; target: Selection; moved: boolean; done: boolean };
  let press: Press | null = null;
  const canvas = v.renderer.domElement;
  // On the container, capturing, so it runs before the orbit controls see the press.
  container.addEventListener("pointerdown", (e) => {
    if (e.button !== 0) return;
    const target = pick(v, e);
    press = { x: e.clientX, y: e.clientY, shift: e.shiftKey, target, moved: false, done: false };
    if (target && pressItem(target, e.shiftKey)) press.done = true;
    else if (target?.t === "node") v.controls.enabled = false;   // a drag moves the point, not the eye
  }, { capture: true });
  canvas.addEventListener("pointermove", (e) => {
    if (!press || press.done) return;
    if (Math.hypot(e.clientX - press.x, e.clientY - press.y) > 3) press.moved = true;
    const target = press.target;
    if (!press.moved || target?.t !== "node") return;
    const node = nodeById(state.formula, target.id);
    if (!node) return;
    const spot = dragSpot(rays(v, e).board, objectOf(node), node.position.z, snap);
    if (spot) moveNode(node.id, spot);
  });
  const release = (e: PointerEvent): void => {
    const p = press;
    press = null;
    v.controls.enabled = true;
    if (!p || p.done || p.moved || Math.hypot(e.clientX - p.x, e.clientY - p.y) > 3) return;
    if (p.target) clickItem(p.target, p.shift);
    else clickSpace(state.placing ? spotUnder(rays(v, e).board, state.formula.objects ?? [], snap) : null);
  };
  canvas.addEventListener("pointerup", release);
  canvas.addEventListener("pointercancel", () => { press = null; v.controls.enabled = true; });
}

function create(container: HTMLElement): View {
  const renderer = new THREE.WebGLRenderer({ antialias: true });
  renderer.setPixelRatio(window.devicePixelRatio);
  container.append(renderer.domElement);
  const scene = new THREE.Scene();
  scene.background = new THREE.Color("#fbfaf7");
  scene.add(new THREE.HemisphereLight("#ffffff", "#b9ad8f", 1.6));
  const sun = new THREE.DirectionalLight("#ffffff", 1.6);
  sun.position.set(-4, 6, 10);
  scene.add(sun);
  const camera = new THREE.PerspectiveCamera(40, 1, 0.05, 500);
  camera.up.set(0, 0, 1);
  scene.add(camera);
  camera.add(new THREE.DirectionalLight("#ffffff", 0.6));   // a light from the eye, so nothing is ever black
  const controls = new OrbitControls(camera, renderer.domElement);
  controls.enableDamping = true;
  const v: View = { renderer, scene, camera, controls, board: null, waves: [], running: false };

  listen(v, container);
  new ResizeObserver(() => resize(v, container)).observe(container);
  resize(v, container);
  return v;
}

function resize(v: View, container: HTMLElement): void {
  const { width, height } = container.getBoundingClientRect();
  if (width < 1 || height < 1) return;
  v.renderer.setSize(width, height);
  v.camera.aspect = width / height;
  v.camera.updateProjectionMatrix();
}

function animate(v: View): void {
  if (!v.running) return;
  requestAnimationFrame(() => animate(v));
  const swing = Math.sin((performance.now() / 1000) * 2 * Math.PI * WAVE_SWING) * WAVE_HEIGHT, show = checked("waves");
  for (const wave of v.waves) {
    wave.line.visible = show;
    if (!show) continue;
    const attr = wave.line.geometry.getAttribute("position") as THREE.BufferAttribute, arr = attr.array as Float32Array;
    for (let k = 0; k < wave.height.length; k++) {
      const h = (wave.height[k] ?? 0) * swing;
      for (let c = 0; c < 3; c++) arr[k * 3 + c] = wave.base[k * 3 + c]! + wave.out[k * 3 + c]! * h;
    }
    attr.needsUpdate = true;
  }
  v.controls.update();
  v.renderer.render(v.scene, v.camera);
}

/** Rebuilds the board from the current formula and report. */
export function render3d(): void {
  if (!view) return;
  if (view.board) {
    view.scene.remove(view.board);
    dispose(view.board);
  }
  const { board, waves } = buildBoard();
  view.scene.add(board);
  view.board = board;
  view.waves = waves;
}

/** Frames the whole board, seen from the front and above (the sheet's bottom edge nearest). */
export function fit3d(): void {
  if (!view?.board) return;
  const box = new THREE.Box3();
  view.board.children.forEach((x) => { if (!(x instanceof THREE.GridHelper)) box.expandByObject(x); });
  if (box.isEmpty()) box.set(new THREE.Vector3(-2, -2, 0), new THREE.Vector3(2, 2, 0));
  const centre = box.getCenter(new THREE.Vector3()), radius = Math.max(1, box.getBoundingSphere(new THREE.Sphere()).radius);
  const distance = (radius / Math.sin(THREE.MathUtils.degToRad(view.camera.fov / 2))) * 1.05;
  view.controls.target.copy(centre);
  view.camera.position.copy(centre).add(new THREE.Vector3(0, -0.72, 0.69).multiplyScalar(distance));
  view.camera.near = distance / 200;
  view.camera.far = distance * 20;
  view.camera.updateProjectionMatrix();
  view.controls.update();
}

/** Shows the view in container (made the first time) and starts drawing. */
export function show3d(container: HTMLElement): void {
  const first = view === null;
  view ??= create(container);
  resize(view, container);
  render3d();
  if (first) fit3d();
  if (!view.running) {
    view.running = true;
    animate(view);
  }
}

/** Stops drawing while the view is hidden. */
export function hide3d(): void {
  if (view) view.running = false;
}
